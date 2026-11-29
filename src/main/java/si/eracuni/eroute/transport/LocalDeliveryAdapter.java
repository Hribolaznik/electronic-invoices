package si.eracuni.eroute.transport;

import org.springframework.stereotype.Component;
import si.eracuni.eroute.document.DocumentRecord;
import si.eracuni.eroute.routing.Channel;
import si.eracuni.eroute.routing.RouteDecision;

/** Sender and recipient are both our customers: hand over internally (the inbox itself is not in the prototype). */
@Component
public class LocalDeliveryAdapter implements TransportAdapter {
  @Override
  public Channel channel() {
    return Channel.LOCAL;
  }

  @Override
  public SendResult send(DocumentRecord doc, byte[] payload, RouteDecision route) {
    return new SendResult("local-" + doc.id(), true, "local-receipt-" + doc.id());
  }
}
