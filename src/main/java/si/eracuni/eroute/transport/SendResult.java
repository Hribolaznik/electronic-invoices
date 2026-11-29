package si.eracuni.eroute.transport;

/** delivered = the network already confirmed delivery (e.g. an AS4 receipt from C3), so no polling is needed. */
public record SendResult(String transportMessageId, boolean delivered, String receiptRef) {}
