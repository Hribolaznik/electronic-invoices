package si.eracuni.eroute.validation;

/** The routing envelope fields pulled out of the invoice body, whatever its syntax. */
public record InvoiceMetadata(
    String documentType,
    String invoiceNumber,
    String issueDate,
    String currency,
    String payableAmount,
    String senderTaxId,
    String recipientTaxId,
    String recipientEndpointId,
    String customizationId) {

  public static InvoiceMetadata empty() {
    return new InvoiceMetadata(null, null, null, null, null, null, null, null, null);
  }
}
