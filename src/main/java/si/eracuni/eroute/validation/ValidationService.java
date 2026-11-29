package si.eracuni.eroute.validation;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import si.eracuni.eroute.common.EroutProperties;
import si.eracuni.eroute.common.SafeXml;
import si.eracuni.eroute.document.DocumentFormat;

/** Parse (XXE-safe) -> detect syntax -> extract envelope -> run the syntax's rule sets. */
@Service
public class ValidationService {
  private final En16931Validator en16931;
  private final EslogValidator eslog;
  private final EroutProperties props;

  public ValidationService(En16931Validator en16931, EslogValidator eslog, EroutProperties props) {
    this.en16931 = en16931;
    this.eslog = eslog;
    this.props = props;
  }

  public ValidationReport validate(byte[] payload) {
    List<ValidationIssue> issues = new ArrayList<>();
    Document doc;
    try {
      doc = SafeXml.parse(payload);
    } catch (Exception e) {
      issues.add(ValidationIssue.error("XML-WELLFORMED", null, "Not well-formed or forbidden XML: " + e.getMessage()));
      return new ValidationReport(DocumentFormat.UNKNOWN, InvoiceMetadata.empty(), List.of(), issues);
    }
    DocumentFormat format = FormatDetector.detect(doc.getDocumentElement());
    InvoiceMetadata meta = MetadataExtractor.extract(format, doc);
    List<String> artefacts = switch (format) {
      case ESLOG_2_0 -> eslog.validate(doc, issues);
      case UBL_2_1, CII_D16B -> en16931.validate(doc,
          "CREDIT_NOTE".equals(meta.documentType()) && format == DocumentFormat.UBL_2_1,
          format == DocumentFormat.CII_D16B,
          props.validation().peppolRulesForPeppolDocuments() && En16931Validator.declaresPeppol(meta.customizationId()),
          issues);
      case UNKNOWN -> {
        issues.add(ValidationIssue.error("FORMAT", "/",
            "Unsupported document: root {" + doc.getDocumentElement().getNamespaceURI() + "}"
                + doc.getDocumentElement().getLocalName() + ". Supported: e-SLOG 2.0, UBL 2.1, CII D16B"));
        yield List.of();
      }
    };
    return new ValidationReport(format, meta, artefacts, issues);
  }
}
