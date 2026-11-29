package si.eracuni.eroute.ingestion;

public class PayloadTooLargeException extends RuntimeException {
  public PayloadTooLargeException(long size, long max) {
    super("Payload of " + size + " bytes exceeds the limit of " + max + " bytes");
  }
}
