package si.eracuni.eroute.validation;

import static si.eracuni.eroute.validation.Xpaths.nodes;
import static si.eracuni.eroute.validation.Xpaths.p;
import static si.eracuni.eroute.validation.Xpaths.text;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.transform.dom.DOMSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXParseException;
import si.eracuni.eroute.common.EroutProperties;
import si.eracuni.eroute.common.TaxNumbers;

/**
 * e-SLOG 2.0 validation.
 *
 * <p>Step 1 (optional): XSD validation against the official GZS schema, if {@code eroute.validation.eslog-xsd}
 * points to it. The schema is not redistributable from here, so drop the GZS download into that path.
 *
 * <p>Step 2: built-in business rules covering the fields routing and UJP need. These are a stand-in for the GZS
 * business rules; rule IDs are prefixed {@code SI-ESLOG-PROTO}.
 */
@Component
public class EslogValidator {
  private static final Logger log = LoggerFactory.getLogger(EslogValidator.class);
  private static final Set<String> TYPE_CODES = Set.of("380", "381", "383", "384", "386", "389", "393", "326");
  private static final String RULES_VERSION = "si.eracuni:eslog-proto-rules:0.1.0";

  private final Schema schema;
  private final String schemaArtefact;

  public EslogValidator(EroutProperties props) throws Exception {
    Path xsd = props.validation() == null ? null : props.validation().eslogXsd();
    if (xsd != null && !xsd.toString().isBlank() && Files.exists(xsd)) {
      SchemaFactory sf = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
      sf.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
      sf.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "file");
      this.schema = sf.newSchema(xsd.toFile());
      this.schemaArtefact = "gzs:eslog-2.0-xsd:" + xsd.getFileName();
      log.info("e-SLOG 2.0 XSD loaded from {}", xsd);
    } else {
      this.schema = null;
      this.schemaArtefact = null;
      log.warn("No e-SLOG 2.0 XSD configured (eroute.validation.eslog-xsd); only built-in e-SLOG rules will run");
    }
  }

  public List<String> validate(Document d, List<ValidationIssue> out) {
    List<String> artefacts = new ArrayList<>();
    if (schema != null) {
      artefacts.add(schemaArtefact);
      xsd(d, out);
    }
    artefacts.add(RULES_VERSION);
    rules(d, out);
    return artefacts;
  }

  private void xsd(Document d, List<ValidationIssue> out) {
    try {
      Validator v = schema.newValidator();
      v.setErrorHandler(new ErrorHandler() {
        @Override public void warning(SAXParseException e) {
          out.add(ValidationIssue.warning("XSD", "line " + e.getLineNumber(), e.getMessage()));
        }
        @Override public void error(SAXParseException e) {
          out.add(ValidationIssue.error("XSD", "line " + e.getLineNumber(), e.getMessage()));
        }
        @Override public void fatalError(SAXParseException e) {
          error(e);
        }
      });
      v.validate(new DOMSource(d));
    } catch (Exception e) {
      out.add(ValidationIssue.error("XSD", null, e.getMessage()));
    }
  }

  private void rules(Document d, List<ValidationIssue> out) {
    String m = "/Invoice/M_INVOIC";
    if (nodes(d, p(m)).getLength() != 1) {
      out.add(ValidationIssue.error("SI-ESLOG-PROTO-01", "/Invoice", "Exactly one M_INVOIC message is required"));
      return;
    }
    String type = text(d, p(m + "/S_BGM/C_C002/D_1001"));
    if (type == null || !TYPE_CODES.contains(type)) {
      out.add(ValidationIssue.error("SI-ESLOG-PROTO-02", "S_BGM/C_C002/D_1001",
          "Document type code missing or not supported: " + type));
    }
    if (text(d, p(m + "/S_BGM/C_C106/D_1004")) == null) {
      out.add(ValidationIssue.error("SI-ESLOG-PROTO-03", "S_BGM/C_C106/D_1004", "Invoice number is required"));
    }
    String issue = text(d, p(m + "/S_DTM/C_C507[*[local-name()='D_2005']='137']/D_2380"));
    if (issue == null) {
      out.add(ValidationIssue.error("SI-ESLOG-PROTO-04", "S_DTM[137]", "Issue date (DTM qualifier 137) is required"));
    } else {
      try {
        LocalDate.parse(issue);
      } catch (Exception e) {
        out.add(ValidationIssue.error("SI-ESLOG-PROTO-04", "S_DTM[137]", "Issue date must be YYYY-MM-DD: " + issue));
      }
    }
    party(d, "SE", "seller", "SI-ESLOG-PROTO-05", out);
    party(d, "BY", "buyer", "SI-ESLOG-PROTO-06", out);
    String cur = text(d, p(m + "/G_SG7/S_CUX/C_C504/D_6345"));
    if (cur == null || !cur.matches("[A-Z]{3}")) {
      out.add(ValidationIssue.error("SI-ESLOG-PROTO-07", "G_SG7/S_CUX", "Invoice currency (ISO 4217) is required"));
    }
    NodeList lines = nodes(d, p(m + "/G_SG26"));
    if (lines.getLength() == 0) {
      out.add(ValidationIssue.error("SI-ESLOG-PROTO-08", "G_SG26", "At least one invoice line is required"));
    }
    BigDecimal due = amount(d, m + "/G_SG50/S_MOA/C_C516[*[local-name()='D_5025']='9']/D_5004",
        "SI-ESLOG-PROTO-09", "Amount due (MOA 9)", true, out);
    BigDecimal lineTotal = amount(d, m + "/G_SG50/S_MOA/C_C516[*[local-name()='D_5025']='79']/D_5004",
        "SI-ESLOG-PROTO-10", "Sum of line amounts (MOA 79)", true, out);
    BigDecimal taxTotal = amount(d, m + "/G_SG50/S_MOA/C_C516[*[local-name()='D_5025']='176']/D_5004",
        "SI-ESLOG-PROTO-11", "Total VAT (MOA 176)", false, out);
    BigDecimal grand = amount(d, m + "/G_SG50/S_MOA/C_C516[*[local-name()='D_5025']='388']/D_5004",
        "SI-ESLOG-PROTO-12", "Total with VAT (MOA 388)", false, out);

    if (lineTotal != null && lines.getLength() > 0) {
      BigDecimal sum = BigDecimal.ZERO;
      for (int i = 0; i < lines.getLength(); i++) {
        String v = text(lines.item(i), p("G_SG27/S_MOA/C_C516[*[local-name()='D_5025']='203']/D_5004"));
        if (v == null) {
          out.add(ValidationIssue.error("SI-ESLOG-PROTO-13", "G_SG26[" + (i + 1) + "]", "Line net amount (MOA 203) is required"));
          sum = null;
          break;
        }
        sum = sum.add(new BigDecimal(v));
      }
      if (sum != null && sum.compareTo(lineTotal) != 0) {
        out.add(ValidationIssue.error("SI-ESLOG-PROTO-14", "G_SG50/MOA 79",
            "Sum of line amounts " + sum + " does not equal MOA 79 " + lineTotal));
      }
    }
    if (grand != null && lineTotal != null && taxTotal != null && lineTotal.add(taxTotal).compareTo(grand) != 0) {
      out.add(ValidationIssue.warning("SI-ESLOG-PROTO-15", "G_SG50/MOA 388",
          "MOA 79 + MOA 176 does not equal MOA 388 (allowances/charges are not checked by the prototype rules)"));
    }
    if (due != null && due.signum() < 0 && "380".equals(type)) {
      out.add(ValidationIssue.error("SI-ESLOG-PROTO-16", "G_SG50/MOA 9", "Amount due on an invoice must not be negative"));
    }
  }

  private void party(Document d, String role, String label, String rule, List<ValidationIssue> out) {
    String g = "/Invoice/M_INVOIC/G_SG2[*[local-name()='S_NAD']/*[local-name()='D_3035']='" + role + "']";
    if (nodes(d, p(g)).getLength() == 0) {
      out.add(ValidationIssue.error(rule, "G_SG2/S_NAD[" + role + "]", "The " + label + " party (NAD " + role + ") is required"));
      return;
    }
    if (text(d, p(g + "/S_NAD/C_C080/D_3036")) == null) {
      out.add(ValidationIssue.error(rule, "G_SG2/S_NAD[" + role + "]/C_C080", "The " + label + " name is required"));
    }
    String tax = TaxNumbers.normalize(MetadataExtractor.eslogPartyTax(d, role));
    if (tax == null) {
      out.add(ValidationIssue.error(rule, "G_SG2[" + role + "]/G_SG3/S_RFF", "The " + label + " VAT ID or tax number (RFF VA/AHP) is required"));
    } else if (TaxNumbers.isSlovenian(tax) && !TaxNumbers.hasValidChecksum(tax)) {
      out.add(ValidationIssue.error("SI-ESLOG-PROTO-17", "G_SG2[" + role + "]/G_SG3/S_RFF",
          "The " + label + " Slovenian tax number " + tax + " has an invalid check digit"));
    }
  }

  private BigDecimal amount(Document d, String path, String rule, String label, boolean required,
      List<ValidationIssue> out) {
    String v = text(d, p(path));
    if (v == null) {
      if (required) {
        out.add(ValidationIssue.error(rule, "G_SG50", label + " is required"));
      }
      return null;
    }
    try {
      return new BigDecimal(v);
    } catch (NumberFormatException e) {
      out.add(ValidationIssue.error(rule, "G_SG50", label + " is not a number: " + v));
      return null;
    }
  }
}
