package si.eracuni.eroute.validation;

import java.util.List;
import si.eracuni.eroute.document.DocumentFormat;

/** artefacts: the versioned rule sets that were applied, stored with the document so old decisions stay explainable. */
public record ValidationReport(
    DocumentFormat format, InvoiceMetadata metadata, List<String> artefacts, List<ValidationIssue> issues) {

  public boolean isValid() {
    return issues.stream().noneMatch(i -> i.severity() == ValidationIssue.Severity.ERROR);
  }
}
