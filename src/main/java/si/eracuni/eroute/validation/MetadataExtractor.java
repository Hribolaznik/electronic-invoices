package si.eracuni.eroute.validation;

import static si.eracuni.eroute.validation.Xpaths.p;
import static si.eracuni.eroute.validation.Xpaths.text;

import org.w3c.dom.Document;
import si.eracuni.eroute.common.TaxNumbers;
import si.eracuni.eroute.document.DocumentFormat;

/** Reads the routing envelope (who sends to whom, which invoice) from each supported syntax. */
public final class MetadataExtractor {
  private MetadataExtractor() {}

  public static InvoiceMetadata extract(DocumentFormat format, Document doc) {
    return switch (format) {
      case UBL_2_1 -> ubl(doc);
      case CII_D16B -> cii(doc);
      case ESLOG_2_0 -> eslog(doc);
      case UNKNOWN -> InvoiceMetadata.empty();
    };
  }

  private static InvoiceMetadata ubl(Document d) {
    boolean credit = "CreditNote".equals(d.getDocumentElement().getLocalName());
    String root = credit ? "/CreditNote" : "/Invoice";
    String sup = root + "/AccountingSupplierParty/Party";
    String cus = root + "/AccountingCustomerParty/Party";
    String endpoint = text(d, p(cus + "/EndpointID"));
    String endpointScheme = text(d, p(cus + "/EndpointID/@schemeID"));
    return new InvoiceMetadata(
        credit ? "CREDIT_NOTE" : "INVOICE",
        text(d, p(root + "/ID")),
        text(d, p(root + "/IssueDate")),
        text(d, p(root + "/DocumentCurrencyCode")),
        text(d, p(root + "/LegalMonetaryTotal/PayableAmount")),
        TaxNumbers.normalize(first(
            text(d, p(sup + "/PartyTaxScheme/CompanyID")),
            text(d, p(sup + "/PartyLegalEntity/CompanyID")))),
        TaxNumbers.normalize(first(
            text(d, p(cus + "/PartyTaxScheme/CompanyID")),
            text(d, p(cus + "/PartyLegalEntity/CompanyID")))),
        endpoint == null ? null : (endpointScheme == null ? endpoint : endpointScheme + ":" + endpoint),
        text(d, p(root + "/CustomizationID")));
  }

  private static InvoiceMetadata cii(Document d) {
    String tx = "/CrossIndustryInvoice/SupplyChainTradeTransaction/ApplicableHeaderTradeAgreement";
    String settle = "/CrossIndustryInvoice/SupplyChainTradeTransaction/ApplicableHeaderTradeSettlement";
    String typeCode = text(d, p("/CrossIndustryInvoice/ExchangedDocument/TypeCode"));
    String endpoint = text(d, p(tx + "/BuyerTradeParty/URIUniversalCommunication/URIID"));
    String endpointScheme = text(d, p(tx + "/BuyerTradeParty/URIUniversalCommunication/URIID/@schemeID"));
    return new InvoiceMetadata(
        "381".equals(typeCode) ? "CREDIT_NOTE" : "INVOICE",
        text(d, p("/CrossIndustryInvoice/ExchangedDocument/ID")),
        isoDate(text(d, p("/CrossIndustryInvoice/ExchangedDocument/IssueDateTime/DateTimeString"))),
        text(d, p(settle + "/InvoiceCurrencyCode")),
        text(d, p(settle + "/SpecifiedTradeSettlementHeaderMonetarySummation/DuePayableAmount")),
        TaxNumbers.normalize(text(d, p(tx + "/SellerTradeParty/SpecifiedTaxRegistration/ID"))),
        TaxNumbers.normalize(text(d, p(tx + "/BuyerTradeParty/SpecifiedTaxRegistration/ID"))),
        endpoint == null ? null : (endpointScheme == null ? endpoint : endpointScheme + ":" + endpoint),
        text(d, p("/CrossIndustryInvoice/ExchangedDocumentContext/GuidelineSpecifiedDocumentContextParameter/ID")));
  }

  private static InvoiceMetadata eslog(Document d) {
    String m = "/Invoice/M_INVOIC";
    String typeCode = text(d, p(m + "/S_BGM/C_C002/D_1001"));
    return new InvoiceMetadata(
        "381".equals(typeCode) ? "CREDIT_NOTE" : "INVOICE",
        text(d, p(m + "/S_BGM/C_C106/D_1004")),
        text(d, p(m + "/S_DTM/C_C507[*[local-name()='D_2005']='137']/D_2380")),
        text(d, p(m + "/G_SG7/S_CUX/C_C504/D_6345")),
        text(d, p(m + "/G_SG50/S_MOA/C_C516[*[local-name()='D_5025']='9']/D_5004")),
        TaxNumbers.normalize(eslogPartyTax(d, "SE")),
        TaxNumbers.normalize(eslogPartyTax(d, "BY")),
        null,
        null);
  }

  /** NAD party (SE = seller, BY = buyer) -> RFF VA (VAT ID), falling back to AHP (tax number). */
  static String eslogPartyTax(Document d, String role) {
    String g = "/Invoice/M_INVOIC/G_SG2[*[local-name()='S_NAD']/*[local-name()='D_3035']='" + role + "']";
    return first(
        text(d, p(g + "/G_SG3/S_RFF/C_C506[*[local-name()='D_1153']='VA']/D_1154")),
        text(d, p(g + "/G_SG3/S_RFF/C_C506[*[local-name()='D_1153']='AHP']/D_1154")));
  }

  private static String isoDate(String yyyymmdd) {
    if (yyyymmdd != null && yyyymmdd.matches("\\d{8}")) {
      return yyyymmdd.substring(0, 4) + "-" + yyyymmdd.substring(4, 6) + "-" + yyyymmdd.substring(6);
    }
    return yyyymmdd;
  }

  private static String first(String... values) {
    for (String v : values) {
      if (v != null) {
        return v;
      }
    }
    return null;
  }
}
