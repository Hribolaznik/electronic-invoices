package si.eracuni.eroute.transport;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import si.eracuni.eroute.document.DocumentRecord;
import si.eracuni.eroute.routing.RouteDecision;

/**
 * Builds the envelope that wraps an invoice for the UJP hub.
 *
 * <p>PLACEHOLDER SHAPE: the element names here are this prototype's own (namespace urn:si:eracuni:proto:...). Replace
 * with UJP's published e-invoice envelope schema ("ovojnica") once the adapter is wired to UJP's test environment.
 * What the shape already carries is what the real one needs: document ID, sender/recipient, format, hash, payload.
 */
public final class UjpEnvelope {
  public static final String NS = "urn:si:eracuni:proto:ujp-envelope:0.1";

  private UjpEnvelope() {}

  public static byte[] build(String providerId, DocumentRecord doc, byte[] payload, RouteDecision route) {
    String xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <Envelope xmlns="%s">
          <MessageId>%s</MessageId>
          <SenderProvider>%s</SenderProvider>
          <Sender taxNumber="%s"/>
          <Recipient taxNumber="%s" provider="%s"/>
          <Invoice number="%s" issueDate="%s" amount="%s" currency="%s"/>
          <Payload format="%s" sha256="%s" fileName="%s.xml">%s</Payload>
        </Envelope>
        """.formatted(NS, esc(doc.id()), esc(providerId), esc(doc.senderTaxId()), esc(doc.recipientTaxId()),
        esc(route.provider()), esc(doc.invoiceNumber()), esc(doc.issueDate()), esc(doc.payableAmount()),
        esc(doc.currency()), doc.format(), doc.sha256(), esc(doc.id()), Base64.getEncoder().encodeToString(payload));
    return xml.getBytes(StandardCharsets.UTF_8);
  }

  private static String esc(String s) {
    if (s == null) {
      return "";
    }
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
  }
}
