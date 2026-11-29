package si.eracuni.eroute.integration;

import java.time.OffsetDateTime;

/**
 * One status change, as an accounting program sees it (changes feed and webhook body).
 * eventId is monotonically increasing per platform: store the last one you processed and ask for "after" it.
 */
public record StatusEvent(
    long eventId, String documentId, String invoiceNumber, String recipientTaxId, String fromStatus,
    String status, String detail, String receiptRef, String sha256, OffsetDateTime at) {}
