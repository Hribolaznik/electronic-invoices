package si.eracuni.eroute.validation;

import com.helger.diver.api.coord.DVRCoordinate;
import com.helger.phive.api.execute.ValidationExecutionManager;
import com.helger.phive.api.executorset.IValidationExecutorSet;
import com.helger.phive.api.executorset.ValidationExecutorSetRegistry;
import com.helger.phive.api.result.ValidationResultList;
import com.helger.phive.api.validity.IValidityDeterminator;
import com.helger.phive.en16931.EN16931Validation;
import com.helger.phive.peppol.PeppolValidation;
import com.helger.phive.peppol.PeppolValidation2026_11;
import com.helger.phive.xml.source.IValidationSourceXML;
import com.helger.phive.xml.source.ValidationSourceXML;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;

/**
 * EN 16931 validation for UBL 2.1 and CII using the official CEN/TC 434 artefacts (XSD + Schematron), and the
 * OpenPeppol BIS Billing 3.0 Schematron for documents that declare the Peppol customization. Executed by phive,
 * which runs the published XSLT-compiled rules on Saxon unchanged.
 */
@Component
public class En16931Validator {
  private static final Logger log = LoggerFactory.getLogger(En16931Validator.class);
  private static final String PEPPOL_MARKER = "urn:fdc:peppol.eu:2017:poacc:billing:3.0";

  private final ValidationExecutorSetRegistry<IValidationSourceXML> registry = new ValidationExecutorSetRegistry<>();

  public En16931Validator() {
    long t = System.currentTimeMillis();
    EN16931Validation.initEN16931(registry);
    PeppolValidation.initStandard(registry);
    log.info("Loaded {} validation executor sets in {} ms", registry.getAll().size(), System.currentTimeMillis() - t);
  }

  public List<String> validate(Document doc, boolean credit, boolean cii, boolean peppol, List<ValidationIssue> out) {
    List<String> artefacts = new ArrayList<>();
    DVRCoordinate cen = cii ? EN16931Validation.VID_CII_1317
        : credit ? EN16931Validation.VID_UBL_CREDIT_NOTE_1317 : EN16931Validation.VID_UBL_INVOICE_1317;
    run(latestActive(cen), doc, artefacts, out);
    if (peppol && !cii) {
      DVRCoordinate bis = credit ? PeppolValidation2026_11.VID_OPENPEPPOL_CREDIT_NOTE_UBL_V3
          : PeppolValidation2026_11.VID_OPENPEPPOL_INVOICE_UBL_V3;
      run(latestActive(bis), doc, artefacts, out);
    }
    return artefacts;
  }

  public static boolean declaresPeppol(String customizationId) {
    return customizationId != null && customizationId.contains(PEPPOL_MARKER);
  }

  /** Pick the newest rule-set version of the same artefact that is active today (versions are pinned and recorded). */
  private IValidationExecutorSet<IValidationSourceXML> latestActive(DVRCoordinate c) {
    IValidationExecutorSet<IValidationSourceXML> ves =
        registry.getLatestReleaseActiveVersion(c.getGroupID(), c.getArtifactID(), null, OffsetDateTime.now());
    return ves != null ? ves : registry.getOfID(c);
  }

  private void run(IValidationExecutorSet<IValidationSourceXML> ves, Document doc, List<String> artefacts,
      List<ValidationIssue> out) {
    artefacts.add(ves.getID().getAsSingleID());
    ValidationResultList result = ValidationExecutionManager.executeValidation(
        IValidityDeterminator.createDefault(), ves, ValidationSourceXML.create(null, doc), Locale.US);
    result.forEachFlattened(err -> {
      String loc = err.hasErrorLocation() ? err.getErrorLocation().getAsString() : null;
      String field = err.getErrorFieldName();
      String where = field != null ? field : loc;
      String text = err.getErrorText(Locale.US);
      if (err.isError()) {
        out.add(ValidationIssue.error(err.getErrorID(), where, text));
      } else if (err.getErrorLevel().isGE(com.helger.diagnostics.error.level.EErrorLevel.WARN)) {
        out.add(ValidationIssue.warning(err.getErrorID(), where, text));
      }
    });
  }
}
