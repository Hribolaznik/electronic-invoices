package si.eracuni.eroute.mock;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import si.eracuni.eroute.common.Hashing;
import si.eracuni.eroute.common.SafeXml;
import si.eracuni.eroute.transport.UjpEnvelope;
import si.eracuni.eroute.transport.UjpTransportAdapter.CommitResponse;
import si.eracuni.eroute.transport.UjpTransportAdapter.DeliveryResponse;
import si.eracuni.eroute.transport.UjpTransportAdapter.SendResponse;

/**
 * Stand-in for UJP's B2B web service, so the whole send path runs without UJP test access.
 * send (idempotent on MessageId, checks payload hash) -> commit -> delivery check moving PENDING -> DELIVERED -> APPROVED/REJECTED.
 */
@RestController
@RequestMapping("/mock/ujp/b2b")
@ConditionalOnProperty(name = "eroute.mock.enabled", havingValue = "true")
public class MockUjpController {
  private record Tx(String id, String messageId, String recipient, Instant committedAt) {}

  private final MockProperties props;
  private final Map<String, Tx> byId = new ConcurrentHashMap<>();
  private final Map<String, String> byMessageId = new ConcurrentHashMap<>();
  private final AtomicInteger sends = new AtomicInteger();

  public MockUjpController(MockProperties props) {
    this.props = props;
  }

  @PostMapping(value = "/send", consumes = MediaType.APPLICATION_XML_VALUE)
  public ResponseEntity<?> send(@RequestBody byte[] envelope) throws Exception {
    if (sends.incrementAndGet() <= props.failFirstSends()) {
      return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "mock outage"));
    }
    Document d = SafeXml.parse(envelope);
    Element root = d.getDocumentElement();
    if (!UjpEnvelope.NS.equals(root.getNamespaceURI())) {
      return ResponseEntity.badRequest().body(Map.of("error", "unknown envelope"));
    }
    String messageId = child(root, "MessageId").getTextContent().trim();
    Element payload = child(root, "Payload");
    byte[] invoice = Base64.getDecoder().decode(payload.getTextContent().trim());
    if (!Hashing.sha256Hex(invoice).equals(payload.getAttribute("sha256"))) {
      return ResponseEntity.badRequest().body(Map.of("error", "payload hash mismatch"));
    }
    String recipient = child(root, "Recipient").getAttribute("taxNumber");
    String txId = byMessageId.computeIfAbsent(messageId, m -> {
      String id = "UJP-" + UUID.randomUUID();
      byId.put(id, new Tx(id, m, recipient, null));
      return id;
    });
    return ResponseEntity.ok(new SendResponse(txId, "RECEIVED"));
  }

  @PostMapping("/commit/{tx}")
  public ResponseEntity<?> commit(@PathVariable("tx") String txId) {
    Tx tx = byId.get(txId);
    if (tx == null) {
      return ResponseEntity.notFound().build();
    }
    byId.computeIfPresent(txId, (k, t) -> t.committedAt() != null ? t : new Tx(t.id(), t.messageId(), t.recipient(), Instant.now()));
    return ResponseEntity.ok(new CommitResponse(txId, "COMMITTED"));
  }

  @GetMapping("/delivery/{tx}")
  public ResponseEntity<?> delivery(@PathVariable("tx") String txId) {
    Tx tx = byId.get(txId);
    if (tx == null) {
      return ResponseEntity.notFound().build();
    }
    if (tx.committedAt() == null) {
      return ResponseEntity.ok(new DeliveryResponse(txId, "PENDING", null, "not committed"));
    }
    Instant now = Instant.now();
    Instant delivered = tx.committedAt().plus(props.deliveryDelay());
    if (now.isBefore(delivered)) {
      return ResponseEntity.ok(new DeliveryResponse(txId, "PENDING", null, null));
    }
    String receipt = "RCPT-" + txId.substring(4, 12);
    if (now.isBefore(delivered.plus(props.approvalDelay()))) {
      return ResponseEntity.ok(new DeliveryResponse(txId, "DELIVERED", receipt, null));
    }
    if (props.rejectingRecipients() != null && props.rejectingRecipients().contains(tx.recipient())) {
      return ResponseEntity.ok(new DeliveryResponse(txId, "REJECTED", receipt, "Recipient disputes the invoice (mock)"));
    }
    return ResponseEntity.ok(new DeliveryResponse(txId, "APPROVED", receipt, null));
  }

  private static Element child(Element parent, String localName) {
    var nl = parent.getElementsByTagNameNS(UjpEnvelope.NS, localName);
    if (nl.getLength() == 0) {
      throw new IllegalArgumentException("Missing " + localName);
    }
    return (Element) nl.item(0);
  }
}
