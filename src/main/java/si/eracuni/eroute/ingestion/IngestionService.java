package si.eracuni.eroute.ingestion;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import si.eracuni.eroute.common.EroutProperties;
import si.eracuni.eroute.common.Hashing;
import si.eracuni.eroute.common.UuidV7;
import si.eracuni.eroute.document.DocumentRecord;
import si.eracuni.eroute.document.DocumentRepository;
import si.eracuni.eroute.document.DocumentStatus;
import si.eracuni.eroute.document.StoredIssue;
import si.eracuni.eroute.storage.PayloadStore;
import si.eracuni.eroute.tenant.Tenant;
import si.eracuni.eroute.validation.InvoiceMetadata;
import si.eracuni.eroute.validation.ValidationIssue;
import si.eracuni.eroute.validation.ValidationReport;
import si.eracuni.eroute.validation.ValidationService;

/**
 * The front door: every accepted document gets a UUIDv7 and a SHA-256 hash, is stored, validated synchronously
 * (so the sender gets a machine-readable answer within seconds), and, if valid, queued for dispatch.
 */
@Service
public class IngestionService {
  private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

  private final DocumentRepository documents;
  private final PayloadStore store;
  private final ValidationService validation;
  private final EroutProperties props;
  private final TransactionTemplate tx;

  public IngestionService(DocumentRepository documents, PayloadStore store, ValidationService validation,
      EroutProperties props, TransactionTemplate tx) {
    this.documents = documents;
    this.store = store;
    this.validation = validation;
    this.props = props;
    this.tx = tx;
  }

  public IngestionResult submit(Tenant tenant, byte[] payload, String idempotencyKey) {
    long max = props.ingestion().maxPayloadBytes();
    if (payload.length > max) {
      throw new PayloadTooLargeException(payload.length, max);
    }
    if (idempotencyKey != null) {
      Optional<DocumentRecord> prior = documents.findByIdempotencyKey(tenant.id(), idempotencyKey);
      if (prior.isPresent()) {
        return new IngestionResult(prior.get(), true);
      }
    }
    String sha256 = Hashing.sha256Hex(payload);
    Optional<DocumentRecord> dup = documents.findActiveDuplicate(tenant.id(), sha256);
    if (dup.isPresent()) {
      return new IngestionResult(dup.get(), true);
    }

    String id = UuidV7.generate().toString();
    ValidationReport report = check(tenant, payload);
    List<ValidationIssue> issues = report.issues();
    InvoiceMetadata meta = report.metadata();
    boolean valid = report.isValid();

    String ref = store.put(tenant.id(), id, payload);
    var now = DocumentRepository.now();
    DocumentRecord rec = new DocumentRecord(id, tenant.id(), idempotencyKey, report.format(), meta.documentType(),
        meta.invoiceNumber(), meta.issueDate(), meta.currency(), meta.payableAmount(), meta.senderTaxId(),
        meta.recipientTaxId(), meta.recipientEndpointId(), sha256, payload.length, ref,
        String.join(" ", report.artefacts()), DocumentStatus.RECEIVED, null, null, null, null, null, 0, now, null,
        now, now, null);

    tx.executeWithoutResult(s -> {
      documents.insert(rec);
      documents.addEvent(id, null, DocumentStatus.RECEIVED, "Accepted via REST API, " + payload.length + " bytes");
      documents.saveIssues(id, issues.stream()
          .map(i -> new StoredIssue(i.severity().name(), i.ruleId(), i.location(), i.message())).toList());
      if (valid) {
        documents.transition(id, DocumentStatus.RECEIVED, DocumentStatus.VALIDATED,
            report.format() + " valid against " + String.join(", ", report.artefacts()));
      } else {
        long errors = issues.stream().filter(i -> i.severity() == ValidationIssue.Severity.ERROR).count();
        documents.transition(id, DocumentStatus.RECEIVED, DocumentStatus.INVALID, errors + " validation error(s)");
      }
    });
    log.info("Document {} from tenant {} ({}, {}) -> {}", id, tenant.id(), report.format(), meta.invoiceNumber(),
        valid ? "VALIDATED" : "INVALID");
    return new IngestionResult(documents.find(id).orElseThrow(), false);
  }

  /** Full validation including the envelope checks, without storing anything (also backs the validate-only API). */
  public ValidationReport check(Tenant tenant, byte[] payload) {
    long max = props.ingestion().maxPayloadBytes();
    if (payload.length > max) {
      throw new PayloadTooLargeException(payload.length, max);
    }
    ValidationReport report = validation.validate(payload);
    List<ValidationIssue> issues = new ArrayList<>(report.issues());
    if (report.isValid()) {
      envelopeChecks(tenant, report.metadata(), issues);
    }
    return new ValidationReport(report.format(), report.metadata(), report.artefacts(), List.copyOf(issues));
  }

  /** Plan: "checks the routing envelope and that the sender is a verified customer". */
  private static void envelopeChecks(Tenant tenant, InvoiceMetadata meta, List<ValidationIssue> issues) {
    if (meta.senderTaxId() == null || !meta.senderTaxId().equals(tenant.taxNumber())) {
      issues.add(ValidationIssue.error("SENDER-NOT-VERIFIED", "seller tax ID",
          "Seller tax ID " + meta.senderTaxId() + " does not belong to the authenticated customer"));
    }
    if (meta.recipientTaxId() == null && meta.recipientEndpointId() == null) {
      issues.add(ValidationIssue.error("RECIPIENT-MISSING", "buyer",
          "The buyer has no tax ID or electronic address, so the invoice cannot be routed"));
    }
  }
}
