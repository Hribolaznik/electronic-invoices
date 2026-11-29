package si.eracuni.eroute.transport;

public record DeliveryInfo(State state, String receiptRef, String reason) {
  public enum State { PENDING, DELIVERED, APPROVED, REJECTED, FAILED }
}
