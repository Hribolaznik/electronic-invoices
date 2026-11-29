package si.eracuni.eroute.api;

import java.time.OffsetDateTime;
import java.util.List;
import si.eracuni.eroute.document.DocumentEvent;
import si.eracuni.eroute.document.DocumentRecord;
import si.eracuni.eroute.document.StoredIssue;

public final class ApiDtos {
  private ApiDtos() {}

  public record DocumentView(
      String id, String status, String format, String documentType, String invoiceNumber, String issueDate,
      String currency, String payableAmount, String senderTaxId, String recipientTaxId, String recipientEndpointId,
      String sha256, long sizeBytes, boolean payloadStored, String validationArtefacts, String channel,
      String route, String transportMessageId, String receiptRef, int attempts, String lastError,
      OffsetDateTime receivedAt, OffsetDateTime updatedAt, OffsetDateTime deliveredAt, boolean duplicate,
      List<StoredIssue> issues) {

    public static DocumentView of(DocumentRecord d, List<StoredIssue> issues, boolean duplicate) {
      return new DocumentView(d.id(), d.status().name(), d.format().name(), d.documentType(), d.invoiceNumber(),
          d.issueDate(), d.currency(), d.payableAmount(), d.senderTaxId(), d.recipientTaxId(),
          d.recipientEndpointId(), d.sha256(), d.sizeBytes(), d.payloadRef() != null, d.validationArtefacts(),
          d.channel(), d.routeDetail(), d.transportMessageId(), d.receiptRef(), d.attempts(), d.lastError(),
          d.receivedAt(), d.updatedAt(), d.deliveredAt(), duplicate, issues);
    }
  }

  public record EventView(String from, String to, String detail, String sha256, OffsetDateTime at) {
    public static EventView of(DocumentEvent e) {
      return new EventView(e.fromStatus() == null ? null : e.fromStatus().name(), e.toStatus().name(), e.detail(),
          e.sha256(), e.createdAt());
    }
  }

  public record ErrorView(String error, String message) {}
}
