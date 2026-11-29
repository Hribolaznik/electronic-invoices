package si.eracuni.eroute.api;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import si.eracuni.eroute.common.TaxNumbers;
import si.eracuni.eroute.document.DocumentRecord;
import si.eracuni.eroute.document.DocumentRepository;
import si.eracuni.eroute.ingestion.IngestionService;
import si.eracuni.eroute.integration.EventFeed;
import si.eracuni.eroute.integration.StatusEvent;
import si.eracuni.eroute.routing.RoutingService;
import si.eracuni.eroute.storage.PayloadStore;
import si.eracuni.eroute.tenant.Tenant;
import si.eracuni.eroute.tenant.TenantService;
import si.eracuni.eroute.validation.ValidationIssue;
import si.eracuni.eroute.validation.ValidationReport;

/**
 * The extra endpoints an accounting program needs around "send this invoice":
 * can the buyer receive e-invoices, dry-run validation, an incremental changes feed, webhooks, receipts, and
 * retrieval of the original XML.
 */
@RestController
@RequestMapping("/api/v1")
public class IntegrationController {
  private final TenantService tenants;
  private final RoutingService routing;
  private final IngestionService ingestion;
  private final EventFeed feed;
  private final DocumentRepository documents;
  private final PayloadStore store;

  public IntegrationController(TenantService tenants, RoutingService routing, IngestionService ingestion,
      EventFeed feed, DocumentRepository documents, PayloadStore store) {
    this.tenants = tenants;
    this.routing = routing;
    this.ingestion = ingestion;
    this.feed = feed;
    this.documents = documents;
    this.store = store;
  }

  public record RecipientView(String taxNumber, boolean canReceive, String name, String channel, String source,
      String receivingFormat, String peppolParticipant) {}

  /** Ask before issuing: does this buyer receive e-invoices, and in which format? */
  @GetMapping("/recipients/{taxNumber}")
  public RecipientView recipient(@RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @PathVariable("taxNumber") String taxNumber) {
    auth(apiKey);
    String tax = TaxNumbers.normalize(taxNumber);
    return routing.lookup(tax, null)
        .map(r -> new RecipientView(tax, true, r.recipientName(), r.channel().name(), r.source(), r.receivingFormat(),
            r.peppolParticipant()))
        .orElse(new RecipientView(tax, false, null, null, null, null, null));
  }

  public record ValidateView(boolean valid, String format, String invoiceNumber, String senderTaxId,
      String recipientTaxId, List<String> artefacts, List<ValidationIssue> issues) {}

  /** Same checks as submission, nothing stored or sent. Lets the accounting program fix errors before "Send". */
  @PostMapping(value = "/documents/validate", consumes = {MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_XML_VALUE})
  public ResponseEntity<ValidateView> validate(@RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @RequestBody byte[] payload) {
    Tenant t = auth(apiKey);
    ValidationReport r = ingestion.check(t, payload);
    var m = r.metadata();
    return ResponseEntity.status(r.isValid() ? HttpStatus.OK : HttpStatus.UNPROCESSABLE_CONTENT)
        .body(new ValidateView(r.isValid(), r.format().name(), m.invoiceNumber(), m.senderTaxId(), m.recipientTaxId(),
            r.artefacts(), r.issues()));
  }

  public record EventPage(List<StatusEvent> events, long nextAfter) {}

  /** Incremental changes feed for polling integrations: GET /events?after={last eventId you processed}. */
  @GetMapping("/events")
  public EventPage events(@RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @RequestParam(value = "after", defaultValue = "0") long after,
      @RequestParam(value = "limit", defaultValue = "100") int limit) {
    Tenant t = auth(apiKey);
    List<StatusEvent> events = feed.after(t.id(), after, Math.min(Math.max(limit, 1), 1000));
    return new EventPage(events, events.isEmpty() ? after : events.getLast().eventId());
  }

  public record ReceiptView(String documentId, String invoiceNumber, String status, String channel,
      String receiptRef, String transportMessageId, String recipientTaxId, String sha256, OffsetDateTime deliveredAt) {}

  /** Delivery receipt for the accounting program's records; 404 until the document is delivered. */
  @GetMapping("/documents/{id}/receipt")
  public ResponseEntity<ReceiptView> receipt(@RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @PathVariable("id") String id) {
    Tenant t = auth(apiKey);
    return documents.findForTenant(t.id(), id)
        .filter(d -> d.deliveredAt() != null)
        .map(d -> ResponseEntity.ok(new ReceiptView(d.id(), d.invoiceNumber(), d.status().name(), d.channel(),
            d.receiptRef(), d.transportMessageId(), d.recipientTaxId(), d.sha256(), d.deliveredAt())))
        .orElse(ResponseEntity.notFound().build());
  }

  /** Original XML as received; 410 Gone once deleted after delivery (ZIERDED Art. 18(3)). */
  @GetMapping(value = "/documents/{id}/payload", produces = MediaType.APPLICATION_XML_VALUE)
  public ResponseEntity<byte[]> payload(@RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @PathVariable("id") String id) {
    Tenant t = auth(apiKey);
    DocumentRecord d = documents.findForTenant(t.id(), id).orElse(null);
    if (d == null) {
      return ResponseEntity.notFound().build();
    }
    if (d.payloadRef() == null) {
      return ResponseEntity.status(HttpStatus.GONE).build();
    }
    return ResponseEntity.ok().header("X-Content-SHA256", d.sha256()).body(store.get(d.payloadRef()));
  }

  public record WebhookRequest(String url, String secret) {}

  public record WebhookView(String url, boolean signed) {}

  /** Register where status changes are pushed. Body: {"url": "...", "secret": "..."}. */
  @PutMapping("/webhook")
  public ResponseEntity<WebhookView> setWebhook(@RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @RequestBody WebhookRequest req) {
    Tenant t = auth(apiKey);
    if (req.url() == null || !req.url().matches("https?://.+")) {
      return ResponseEntity.badRequest().build();
    }
    tenants.setWebhook(t.id(), req.url(), req.secret());
    return ResponseEntity.ok(new WebhookView(req.url(), req.secret() != null && !req.secret().isBlank()));
  }

  @GetMapping("/webhook")
  public ResponseEntity<WebhookView> getWebhook(@RequestHeader(value = "X-Api-Key", required = false) String apiKey) {
    Tenant t = auth(apiKey);
    return tenants.webhook(t.id())
        .map(w -> ResponseEntity.ok(new WebhookView(w.url(), w.secret() != null && !w.secret().isBlank())))
        .orElse(ResponseEntity.notFound().build());
  }

  @DeleteMapping("/webhook")
  public ResponseEntity<Void> deleteWebhook(@RequestHeader(value = "X-Api-Key", required = false) String apiKey) {
    tenants.clearWebhook(auth(apiKey).id());
    return ResponseEntity.noContent().build();
  }

  private Tenant auth(String apiKey) {
    return tenants.authenticate(apiKey).orElseThrow(UnauthorizedException::new);
  }

}
