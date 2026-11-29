package si.eracuni.eroute.validation;

import org.w3c.dom.Element;
import si.eracuni.eroute.document.DocumentFormat;

/** Picks the syntax from the root element's namespace. */
public final class FormatDetector {
  public static final String NS_ESLOG = "urn:eslog:2.00";
  public static final String NS_UBL_INVOICE = "urn:oasis:names:specification:ubl:schema:xsd:Invoice-2";
  public static final String NS_UBL_CREDIT_NOTE = "urn:oasis:names:specification:ubl:schema:xsd:CreditNote-2";
  public static final String NS_CII = "urn:un:unece:uncefact:data:standard:CrossIndustryInvoice:100";

  private FormatDetector() {}

  public static DocumentFormat detect(Element root) {
    String ns = root.getNamespaceURI() == null ? "" : root.getNamespaceURI();
    String name = root.getLocalName();
    return switch (ns) {
      case NS_ESLOG -> "Invoice".equals(name) ? DocumentFormat.ESLOG_2_0 : DocumentFormat.UNKNOWN;
      case NS_UBL_INVOICE, NS_UBL_CREDIT_NOTE -> DocumentFormat.UBL_2_1;
      case NS_CII -> DocumentFormat.CII_D16B;
      default -> DocumentFormat.UNKNOWN;
    };
  }
}
