package si.eracuni.eroute.document;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Per-document state machine (plan: received -> validated -> sent -> delivered -> approved / rejected).
 * DISPATCHING is the short-lived "claimed by a worker" state that makes sends idempotent across workers.
 */
public enum DocumentStatus {
  RECEIVED,
  INVALID,
  VALIDATED,
  DISPATCHING,
  SENT,
  DELIVERED,
  APPROVED,
  REJECTED,
  FAILED;

  private static final Map<DocumentStatus, Set<DocumentStatus>> ALLOWED = Map.of(
      RECEIVED, EnumSet.of(VALIDATED, INVALID),
      VALIDATED, EnumSet.of(DISPATCHING),
      DISPATCHING, EnumSet.of(SENT, DELIVERED, VALIDATED, FAILED),
      SENT, EnumSet.of(DELIVERED, REJECTED, FAILED),
      DELIVERED, EnumSet.of(APPROVED, REJECTED),
      INVALID, EnumSet.noneOf(DocumentStatus.class),
      APPROVED, EnumSet.noneOf(DocumentStatus.class),
      REJECTED, EnumSet.noneOf(DocumentStatus.class),
      FAILED, EnumSet.noneOf(DocumentStatus.class));

  public boolean canMoveTo(DocumentStatus next) {
    return ALLOWED.get(this).contains(next);
  }

  public boolean isFinal() {
    return ALLOWED.get(this).isEmpty();
  }
}
