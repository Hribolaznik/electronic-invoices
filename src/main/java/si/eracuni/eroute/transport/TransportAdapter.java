package si.eracuni.eroute.transport;

import si.eracuni.eroute.document.DocumentRecord;
import si.eracuni.eroute.routing.Channel;
import si.eracuni.eroute.routing.RouteDecision;

/** One adapter per outbound network behind one interface (plan: UJP, inter-provider, Peppol). */
public interface TransportAdapter {
  Channel channel();

  /** Must be idempotent on the document ID: re-sending after a crash must not create a second invoice. */
  SendResult send(DocumentRecord doc, byte[] payload, RouteDecision route);

  default DeliveryInfo checkDelivery(DocumentRecord doc) {
    return new DeliveryInfo(DeliveryInfo.State.DELIVERED, doc.receiptRef(), null);
  }
}
