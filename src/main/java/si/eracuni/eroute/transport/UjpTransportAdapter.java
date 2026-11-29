package si.eracuni.eroute.transport;

import java.net.http.HttpClient;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import si.eracuni.eroute.common.EroutProperties;
import si.eracuni.eroute.document.DocumentRecord;
import si.eracuni.eroute.routing.Channel;
import si.eracuni.eroute.routing.RouteDecision;

/**
 * UJP B2B web service for e-route providers: send, commit, delivery check.
 *
 * <p>The real interface (UJPeracun B2B) is a SOAP service with mutual TLS; this adapter speaks to the built-in mock
 * over HTTP/JSON with the same three operations, so swapping in the real client changes only this class.
 */
@Component
public class UjpTransportAdapter implements TransportAdapter {
  private final RestClient http;
  private final String providerId;

  public UjpTransportAdapter(EroutProperties props) {
    var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(props.ujp().timeout()).build());
    factory.setReadTimeout(props.ujp().timeout());
    this.http = RestClient.builder().baseUrl(props.ujp().baseUrl()).requestFactory(factory).build();
    this.providerId = props.ujp().providerId();
  }

  @Override
  public Channel channel() {
    return Channel.UJP;
  }

  public record SendResponse(String transactionId, String status) {}

  public record CommitResponse(String transactionId, String status) {}

  public record DeliveryResponse(String transactionId, String status, String receiptId, String reason) {}

  @Override
  public SendResult send(DocumentRecord doc, byte[] payload, RouteDecision route) {
    try {
      SendResponse sent = http.post().uri("/send")
          .contentType(MediaType.APPLICATION_XML)
          .body(UjpEnvelope.build(providerId, doc, payload, route))
          .retrieve().body(SendResponse.class);
      CommitResponse committed = http.post().uri("/commit/{tx}", sent.transactionId())
          .retrieve().body(CommitResponse.class);
      return new SendResult(committed.transactionId(), false, null);
    } catch (HttpClientErrorException e) {
      throw new TransportException("UJP refused the document: " + e.getStatusCode() + " "
          + e.getResponseBodyAsString(), false, e);
    } catch (RestClientException e) {
      throw new TransportException("UJP unavailable: " + e.getMessage(), true, e);
    }
  }

  @Override
  public DeliveryInfo checkDelivery(DocumentRecord doc) {
    try {
      DeliveryResponse r = http.get().uri("/delivery/{tx}", doc.transportMessageId())
          .retrieve().body(DeliveryResponse.class);
      return new DeliveryInfo(DeliveryInfo.State.valueOf(r.status()), r.receiptId(), r.reason());
    } catch (RestClientException e) {
      return new DeliveryInfo(DeliveryInfo.State.PENDING, null, "delivery check failed: " + e.getMessage());
    }
  }
}
