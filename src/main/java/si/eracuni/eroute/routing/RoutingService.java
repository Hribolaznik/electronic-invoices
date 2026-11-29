package si.eracuni.eroute.routing;

import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import si.eracuni.eroute.document.DocumentRecord;

/** Plan order: UJP list of providers and recipients, then Peppol SMP, then the platform's own registry. */
@Service
public class RoutingService {
  private final List<RecipientLookup> lookups;

  public RoutingService(List<RecipientLookup> lookups) {
    this.lookups = lookups.stream().sorted(Comparator.comparingInt(RecipientLookup::order)).toList();
  }

  public RouteDecision route(DocumentRecord doc) {
    return lookup(doc.recipientTaxId(), doc.recipientEndpointId()).orElseThrow(() -> new UnroutableException(
        "No route for recipient tax ID " + doc.recipientTaxId() + " / endpoint " + doc.recipientEndpointId()
            + " in UJP register, Peppol SMP or local registry"));
  }

  public java.util.Optional<RouteDecision> lookup(String taxNumber, String endpointId) {
    for (RecipientLookup l : lookups) {
      var hit = l.find(taxNumber, endpointId);
      if (hit.isPresent()) {
        return hit;
      }
    }
    return java.util.Optional.empty();
  }

  /**
   * ZIERDED Art. 5(4): the sender's provider converts when the recipient's standard differs. The conversion
   * engine is not part of this prototype; this reports what it would have to do.
   */
  public static String conversionNote(DocumentRecord doc, RouteDecision route) {
    if (route.receivingFormat() == null || route.receivingFormat().equals(doc.format().name())) {
      return "no conversion needed";
    }
    return "conversion " + doc.format() + " -> " + route.receivingFormat() + " required (not in prototype; sent as-is)";
  }
}
