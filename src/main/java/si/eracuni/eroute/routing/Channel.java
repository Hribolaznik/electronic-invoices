package si.eracuni.eroute.routing;

public enum Channel {
  /** UJP B2B hub for e-route providers; also the fallback path to other Slovenian providers. */
  UJP,
  /** Peppol four-corner network over AS4. */
  PEPPOL,
  /** Recipient is our own customer: delivered to their inbox on this platform. */
  LOCAL
}
