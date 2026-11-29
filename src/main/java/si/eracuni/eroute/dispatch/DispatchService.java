package si.eracuni.eroute.dispatch;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import si.eracuni.eroute.common.EroutProperties;
import si.eracuni.eroute.document.DocumentRecord;
import si.eracuni.eroute.document.DocumentRepository;
import si.eracuni.eroute.document.DocumentStatus;
import si.eracuni.eroute.routing.Channel;
import si.eracuni.eroute.routing.RouteDecision;
import si.eracuni.eroute.routing.RoutingService;
import si.eracuni.eroute.routing.UnroutableException;
import si.eracuni.eroute.storage.PayloadStore;
import si.eracuni.eroute.transport.DeliveryInfo;
import si.eracuni.eroute.transport.SendResult;
import si.eracuni.eroute.transport.TransportAdapter;
import si.eracuni.eroute.transport.TransportException;

/**
 * Moves validated documents through routing and transport, and folds delivery information back into the state
 * machine. The database is the queue in this prototype (claim by compare-and-set); the plan's RabbitMQ/Kafka
 * replaces the polling without changing this logic.
 */
@Service
public class DispatchService {
  private static final Logger log = LoggerFactory.getLogger(DispatchService.class);

  private final DocumentRepository documents;
  private final RoutingService routing;
  private final PayloadStore store;
  private final EroutProperties props;
  private final Map<Channel, TransportAdapter> adapters = new EnumMap<>(Channel.class);

  public DispatchService(DocumentRepository documents, RoutingService routing, PayloadStore store,
      EroutProperties props, List<TransportAdapter> adapterList) {
    this.documents = documents;
    this.routing = routing;
    this.store = store;
    this.props = props;
    adapterList.forEach(a -> adapters.put(a.channel(), a));
  }

  public int dispatchDue() {
    int n = 0;
    for (String id : documents.findDueForDispatch(props.dispatch().batchSize())) {
      if (documents.transition(id, DocumentStatus.VALIDATED, DocumentStatus.DISPATCHING, "claimed by dispatcher")) {
        dispatch(documents.find(id).orElseThrow());
        n++;
      }
    }
    return n;
  }

  void dispatch(DocumentRecord doc) {
    RouteDecision route;
    try {
      route = routing.route(doc);
    } catch (UnroutableException e) {
      documents.recordFailure(doc.id(), e.getMessage(), null);
      documents.transition(doc.id(), DocumentStatus.DISPATCHING, DocumentStatus.FAILED, "UNROUTABLE: " + e.getMessage());
      return;
    }
    String note = RoutingService.conversionNote(doc, route);
    documents.recordRoute(doc.id(), route.channel().name(), route.source(), route.describe() + "; " + note);

    TransportAdapter adapter = adapters.get(route.channel());
    try {
      SendResult r = adapter.send(doc, store.get(doc.payloadRef()), route);
      documents.recordSend(doc.id(), r.transportMessageId(), r.receiptRef());
      if (r.delivered()) {
        documents.transition(doc.id(), DocumentStatus.DISPATCHING, DocumentStatus.DELIVERED,
            "Delivered over " + route.channel() + ", receipt " + r.receiptRef() + " (" + route.describe() + "; " + note + ")");
        afterDelivery(doc);
      } else {
        documents.transition(doc.id(), DocumentStatus.DISPATCHING, DocumentStatus.SENT,
            "Sent over " + route.channel() + " as " + r.transportMessageId() + " (" + route.describe() + "; " + note + ")");
      }
    } catch (TransportException e) {
      int attempt = doc.attempts() + 1;
      if (e.isRetryable() && attempt < props.dispatch().maxAttempts()) {
        var backoff = props.dispatch().initialBackoff().multipliedBy(1L << (attempt - 1));
        documents.recordFailure(doc.id(), e.getMessage(), DocumentRepository.now().plus(backoff));
        documents.transition(doc.id(), DocumentStatus.DISPATCHING, DocumentStatus.VALIDATED,
            "Attempt " + attempt + " failed, retry in " + backoff.toMillis() + " ms: " + e.getMessage());
      } else {
        documents.recordFailure(doc.id(), e.getMessage(), null);
        documents.transition(doc.id(), DocumentStatus.DISPATCHING, DocumentStatus.FAILED,
            (e.isRetryable() ? "Gave up after " + attempt + " attempts: " : "Refused: ") + e.getMessage());
      }
    } catch (RuntimeException e) {
      log.error("Unexpected error dispatching {}", doc.id(), e);
      documents.recordFailure(doc.id(), e.toString(), null);
      documents.transition(doc.id(), DocumentStatus.DISPATCHING, DocumentStatus.FAILED, "Internal error: " + e);
    }
  }

  /** Polls networks that report delivery asynchronously (UJP) and applies receipts and approve/reject messages. */
  public void pollDeliveries() {
    for (String id : documents.findAwaitingDeliveryInfo(props.dispatch().batchSize())) {
      DocumentRecord doc = documents.find(id).orElseThrow();
      DeliveryInfo info = adapters.get(Channel.valueOf(doc.channel())).checkDelivery(doc);
      switch (info.state()) {
        case PENDING -> { }
        case DELIVERED -> {
          if (doc.status() == DocumentStatus.SENT) {
            documents.recordReceipt(id, info.receiptRef());
            if (documents.transition(id, DocumentStatus.SENT, DocumentStatus.DELIVERED, "Delivery receipt " + info.receiptRef())) {
              afterDelivery(doc);
            }
          }
        }
        case APPROVED -> {
          if (doc.status() == DocumentStatus.SENT) {
            documents.recordReceipt(id, info.receiptRef());
            if (documents.transition(id, DocumentStatus.SENT, DocumentStatus.DELIVERED, "Delivery receipt " + info.receiptRef())) {
              afterDelivery(doc);
            }
          }
          documents.transition(id, DocumentStatus.DELIVERED, DocumentStatus.APPROVED, "Recipient approved the invoice");
        }
        case REJECTED -> {
          DocumentStatus from = doc.status();
          documents.transition(id, from, DocumentStatus.REJECTED, "Recipient rejected: " + info.reason());
        }
        case FAILED -> {
          if (doc.status() == DocumentStatus.SENT) {
            documents.transition(id, DocumentStatus.SENT, DocumentStatus.FAILED, "Delivery failed: " + info.reason());
          }
        }
      }
    }
  }

  /** Requeue documents whose dispatcher died mid-send. Sends are idempotent on the document ID, so this is safe. */
  public void recoverStuck() {
    var cutoff = DocumentRepository.now().minus(props.dispatch().stuckAfter());
    for (String id : documents.findStuckDispatching(cutoff)) {
      documents.transition(id, DocumentStatus.DISPATCHING, DocumentStatus.VALIDATED, "Recovered stuck dispatch");
    }
  }

  /** ZIERDED Art. 18(3): delete the payload after successful delivery unless the contract says otherwise. */
  private void afterDelivery(DocumentRecord doc) {
    if (props.retention().deletePayloadOnDelivery() && doc.payloadRef() != null) {
      store.delete(doc.payloadRef());
      documents.clearPayloadRef(doc.id());
    }
  }
}
