package si.eracuni.eroute.document;

import java.time.OffsetDateTime;

public record DocumentRecord(
    String id,
    String tenantId,
    String idempotencyKey,
    DocumentFormat format,
    String documentType,
    String invoiceNumber,
    String issueDate,
    String currency,
    String payableAmount,
    String senderTaxId,
    String recipientTaxId,
    String recipientEndpointId,
    String sha256,
    long sizeBytes,
    String payloadRef,
    String validationArtefacts,
    DocumentStatus status,
    String channel,
    String routeSource,
    String routeDetail,
    String transportMessageId,
    String receiptRef,
    int attempts,
    OffsetDateTime nextAttemptAt,
    String lastError,
    OffsetDateTime receivedAt,
    OffsetDateTime updatedAt,
    OffsetDateTime deliveredAt) {}
