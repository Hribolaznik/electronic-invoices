package si.eracuni.eroute.mock;

import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.w3c.dom.Document;
import si.eracuni.eroute.common.SafeXml;
import si.eracuni.eroute.transport.PeppolTransportAdapter.As4Receipt;

/** Stand-in for a receiving Peppol access point (C3): checks the SBDH and answers with a synchronous receipt. */
@RestController
@RequestMapping("/mock/peppol")
@ConditionalOnProperty(name = "eroute.mock.enabled", havingValue = "true")
public class MockPeppolAccessPointController {
  private static final String SBDH_NS = "http://www.unece.org/cefact/namespaces/StandardBusinessDocumentHeader";

  @PostMapping(value = "/as4", consumes = MediaType.APPLICATION_XML_VALUE)
  public ResponseEntity<?> receive(@RequestBody byte[] body) throws Exception {
    Document d = SafeXml.parse(body);
    if (!SBDH_NS.equals(d.getDocumentElement().getNamespaceURI())
        || d.getElementsByTagNameNS(SBDH_NS, "Receiver").getLength() != 1) {
      return ResponseEntity.badRequest().body(Map.of("error", "not a Peppol SBD"));
    }
    String id = UUID.randomUUID().toString();
    return ResponseEntity.ok(new As4Receipt(id + "@mock-ap", "AS4-RCPT-" + id.substring(0, 8), "DELIVERED"));
  }
}
