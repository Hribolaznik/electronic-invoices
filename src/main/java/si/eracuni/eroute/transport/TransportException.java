package si.eracuni.eroute.transport;

/** retryable = transient (timeouts, 5xx); not retryable = the partner refused the document. */
public class TransportException extends RuntimeException {
  private final boolean retryable;

  public TransportException(String message, boolean retryable, Throwable cause) {
    super(message, cause);
    this.retryable = retryable;
  }

  public boolean isRetryable() {
    return retryable;
  }
}
