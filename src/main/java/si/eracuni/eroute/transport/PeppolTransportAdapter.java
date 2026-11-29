package si.eracuni.eroute.transport;

import java.net.http.HttpClient;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import si.eracuni.eroute.common.EroutProperties;
import si.eracuni.eroute.document.DocumentFormat;
import si.eracuni.eroute.document.DocumentRecord;
import si.eracuni.eroute.routing.Channel;
import si.eracuni.eroute.routing.RouteDecision;

/**
 * Peppol corner 2. Wraps the UBL invoice in an SBDH and hands it to the receiving access point; a synchronous
 * receipt means delivery to C3. The prototype posts to the built-in mock; production uses phase4 (AS4, Peppol PKI).
 */
@Component
public class PeppolTransportAdapter implements TransportAdapter {
  private final RestClient http;
  private final String senderScheme;

  public PeppolTransportAdapter(EroutProperties props) {
    var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(props.peppol().timeout()).build());
    factory.setReadTimeout(props.peppol().timeout());
    this.http = RestClient.builder().baseUrl(props.peppol().baseUrl()).requestFactory(factory).build();
    this.senderScheme = props.peppol().senderParticipantScheme();
  }

  @Override
  public Channel channel() {
    return Channel.PEPPOL;
  }

  public record As4Receipt(String messageId, String receiptId, String status) {}

  @Override
  public SendResult send(DocumentRecord doc, byte[] payload, RouteDecision route) {
    if (doc.format() != DocumentFormat.UBL_2_1) {
      throw new TransportException("Peppol BIS Billing 3.0 needs UBL; " + doc.format()
          + " would need conversion first (not in prototype)", false, null);
    }
    String sender = senderScheme + ":SI" + doc.senderTaxId();
    try {
      As4Receipt r = http.post().uri("/as4")
          .contentType(MediaType.APPLICATION_XML)
          .body(Sbdh.wrap(sender, route.peppolParticipant(), doc, payload))
          .retrieve().body(As4Receipt.class);
      return new SendResult(r.messageId(), true, r.receiptId());
    } catch (HttpClientErrorException e) {
      throw new TransportException("Receiving access point refused: " + e.getStatusCode(), false, e);
    } catch (RestClientException e) {
      throw new TransportException("Receiving access point unavailable: " + e.getMessage(), true, e);
    }
  }
}
