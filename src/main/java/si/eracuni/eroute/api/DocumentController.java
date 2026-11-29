package si.eracuni.eroute.api;

import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import si.eracuni.eroute.api.ApiDtos.DocumentView;
import si.eracuni.eroute.api.ApiDtos.EventView;
import si.eracuni.eroute.document.DocumentRepository;
import si.eracuni.eroute.document.DocumentStatus;
import si.eracuni.eroute.ingestion.IngestionResult;
import si.eracuni.eroute.ingestion.IngestionService;
import si.eracuni.eroute.tenant.Tenant;
import si.eracuni.eroute.tenant.TenantService;

/**
 * Outbound document API.
 * <ul>
 *   <li>POST /api/v1/documents: raw XML body; 202 accepted and queued, 422 invalid (with issues), 200 duplicate</li>
 *   <li>GET /api/v1/documents/{id}: status, route, receipt, validation issues</li>
 *   <li>GET /api/v1/documents/{id}/events: full status history with the document hash</li>
 *   <li>GET /api/v1/documents?status=...: the tenant's documents, newest first</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {
  private final IngestionService ingestion;
  private final DocumentRepository documents;
  private final TenantService tenants;

  public DocumentController(IngestionService ingestion, DocumentRepository documents, TenantService tenants) {
    this.ingestion = ingestion;
    this.documents = documents;
    this.tenants = tenants;
  }

  @PostMapping(consumes = {MediaType.APPLICATION_XML_VALUE, MediaType.TEXT_XML_VALUE})
  public ResponseEntity<DocumentView> submit(
      @RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
      @RequestBody byte[] payload) {
    Tenant tenant = auth(apiKey);
    IngestionResult r = ingestion.submit(tenant, payload, idempotencyKey);
    DocumentView view = DocumentView.of(r.document(), documents.issues(r.document().id()), r.duplicate());
    HttpStatus status = r.duplicate() ? HttpStatus.OK
        : r.document().status() == DocumentStatus.INVALID ? HttpStatus.UNPROCESSABLE_CONTENT : HttpStatus.ACCEPTED;
    return ResponseEntity.status(status).location(URI.create("/api/v1/documents/" + r.document().id())).body(view);
  }

  @GetMapping("/{id}")
  public ResponseEntity<DocumentView> get(@RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @PathVariable("id") String id) {
    Tenant tenant = auth(apiKey);
    return documents.findForTenant(tenant.id(), id)
        .map(d -> ResponseEntity.ok(DocumentView.of(d, documents.issues(id), false)))
        .orElse(ResponseEntity.notFound().build());
  }

  @GetMapping("/{id}/events")
  public ResponseEntity<List<EventView>> events(@RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @PathVariable("id") String id) {
    Tenant tenant = auth(apiKey);
    if (documents.findForTenant(tenant.id(), id).isEmpty()) {
      return ResponseEntity.notFound().build();
    }
    return ResponseEntity.ok(documents.events(id).stream().map(EventView::of).toList());
  }

  @GetMapping
  public List<DocumentView> list(@RequestHeader(value = "X-Api-Key", required = false) String apiKey,
      @RequestParam(value = "status", required = false) DocumentStatus status,
      @RequestParam(value = "limit", defaultValue = "50") int limit) {
    Tenant tenant = auth(apiKey);
    return documents.listForTenant(tenant.id(), status, Math.min(Math.max(limit, 1), 500)).stream()
        .map(d -> DocumentView.of(d, List.of(), false)).toList();
  }

  private Tenant auth(String apiKey) {
    return tenants.authenticate(apiKey).orElseThrow(UnauthorizedException::new);
  }
}
