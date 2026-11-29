package si.eracuni.eroute.routing;

import java.util.Optional;

/** One source of "where does this recipient receive invoices?". Implementations are consulted in {@link #order()}. */
public interface RecipientLookup {
  int order();

  /** taxNumber: normalized (no "SI"); endpointId: "scheme:value" electronic address, may be null. */
  Optional<RouteDecision> find(String taxNumber, String endpointId);
}
