package si.eracuni.eroute.document;

import java.time.OffsetDateTime;

public record DocumentEvent(
    long id, String documentId, DocumentStatus fromStatus, DocumentStatus toStatus,
    String detail, String sha256, OffsetDateTime createdAt) {}
