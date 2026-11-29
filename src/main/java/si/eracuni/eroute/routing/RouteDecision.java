package si.eracuni.eroute.routing;

public record RouteDecision(
    Channel channel, String source, String recipientName, String provider, String receivingFormat,
    String peppolParticipant) {

  public String describe() {
    return channel + " via " + source + " (recipient " + recipientName
        + (provider != null ? ", provider " + provider : "")
        + (peppolParticipant != null ? ", participant " + peppolParticipant : "")
        + (receivingFormat != null ? ", receives " + receivingFormat : "") + ")";
  }
}
