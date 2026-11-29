package si.eracuni.eroute.document;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class DocumentRepository {
  private final JdbcClient jdbc;

  public DocumentRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public static OffsetDateTime now() {
    return OffsetDateTime.now(ZoneOffset.UTC);
  }

  public void insert(DocumentRecord d) {
    jdbc.sql("""
        INSERT INTO document (id, tenant_id, idempotency_key, format, document_type, invoice_number, issue_date,
          currency, payable_amount, sender_tax_id, recipient_tax_id, recipient_endpoint_id, sha256, size_bytes,
          payload_ref, validation_artefacts, status, attempts, next_attempt_at, received_at, updated_at)
        VALUES (:id, :tenantId, :idem, :format, :docType, :invoiceNumber, :issueDate, :currency, :payable,
          :sender, :recipient, :endpoint, :sha, :size, :payloadRef, :artefacts, :status, 0, :next, :received, :updated)
        """)
        .param("id", d.id())
        .param("tenantId", d.tenantId())
        .param("idem", d.idempotencyKey())
        .param("format", d.format().name())
        .param("docType", d.documentType())
        .param("invoiceNumber", d.invoiceNumber())
        .param("issueDate", d.issueDate())
        .param("currency", d.currency())
        .param("payable", d.payableAmount())
        .param("sender", d.senderTaxId())
        .param("recipient", d.recipientTaxId())
        .param("endpoint", d.recipientEndpointId())
        .param("sha", d.sha256())
        .param("size", d.sizeBytes())
        .param("payloadRef", d.payloadRef())
        .param("artefacts", d.validationArtefacts())
        .param("status", d.status().name())
        .param("next", d.nextAttemptAt())
        .param("received", d.receivedAt())
        .param("updated", d.updatedAt())
        .update();
  }

  public Optional<DocumentRecord> find(String id) {
    return jdbc.sql("SELECT * FROM document WHERE id = ?").param(id).query(DocumentRepository::map).optional();
  }

  public Optional<DocumentRecord> findForTenant(String tenantId, String id) {
    return jdbc.sql("SELECT * FROM document WHERE id = ? AND tenant_id = ?")
        .param(id).param(tenantId).query(DocumentRepository::map).optional();
  }

  public Optional<DocumentRecord> findByIdempotencyKey(String tenantId, String key) {
    return jdbc.sql("SELECT * FROM document WHERE tenant_id = ? AND idempotency_key = ?")
        .param(tenantId).param(key).query(DocumentRepository::map).optional();
  }

  /** Same bytes from the same tenant, not yet failed: treat as a resubmission, not a new invoice. */
  public Optional<DocumentRecord> findActiveDuplicate(String tenantId, String sha256) {
    return jdbc.sql("""
        SELECT * FROM document WHERE tenant_id = ? AND sha256 = ? AND status NOT IN ('INVALID', 'FAILED')
        ORDER BY received_at LIMIT 1""")
        .param(tenantId).param(sha256).query(DocumentRepository::map).optional();
  }

  public List<DocumentRecord> listForTenant(String tenantId, DocumentStatus status, int limit) {
    if (status == null) {
      return jdbc.sql("SELECT * FROM document WHERE tenant_id = ? ORDER BY id DESC LIMIT ?")
          .param(tenantId).param(limit).query(DocumentRepository::map).list();
    }
    return jdbc.sql("SELECT * FROM document WHERE tenant_id = ? AND status = ? ORDER BY id DESC LIMIT ?")
        .param(tenantId).param(status.name()).param(limit).query(DocumentRepository::map).list();
  }

  public List<String> findDueForDispatch(int limit) {
    return jdbc.sql("""
        SELECT id FROM document WHERE status = 'VALIDATED' AND next_attempt_at <= ?
        ORDER BY next_attempt_at LIMIT ?""")
        .param(now()).param(limit).query(String.class).list();
  }

  public List<String> findAwaitingDeliveryInfo(int limit) {
    return jdbc.sql("SELECT id FROM document WHERE status IN ('SENT', 'DELIVERED') AND channel = 'UJP' ORDER BY updated_at LIMIT ?")
        .param(limit).query(String.class).list();
  }

  public List<String> findStuckDispatching(OffsetDateTime olderThan) {
    return jdbc.sql("SELECT id FROM document WHERE status = 'DISPATCHING' AND updated_at < ?")
        .param(olderThan).query(String.class).list();
  }

  /**
   * Compare-and-set status change plus history row, in one transaction. Returns false when another worker
   * moved the document first, which is what makes concurrent dispatch safe.
   */
  @Transactional
  public boolean transition(String id, DocumentStatus from, DocumentStatus to, String detail) {
    if (!from.canMoveTo(to)) {
      throw new IllegalStateException("Illegal transition " + from + " -> " + to + " for " + id);
    }
    int n = jdbc.sql("UPDATE document SET status = ?, updated_at = ? WHERE id = ? AND status = ?")
        .param(to.name()).param(now()).param(id).param(from.name()).update();
    if (n == 0) {
      return false;
    }
    if (to == DocumentStatus.DELIVERED) {
      jdbc.sql("UPDATE document SET delivered_at = ? WHERE id = ?").param(now()).param(id).update();
    }
    addEvent(id, from, to, detail);
    return true;
  }

  public void addEvent(String id, DocumentStatus from, DocumentStatus to, String detail) {
    jdbc.sql("""
        INSERT INTO document_event (document_id, from_status, to_status, detail, sha256, created_at)
        SELECT id, ?, ?, ?, sha256, ? FROM document WHERE id = ?""")
        .param(from == null ? null : from.name()).param(to.name()).param(truncate(detail, 1024)).param(now()).param(id)
        .update();
  }

  public void recordRoute(String id, String channel, String source, String detail) {
    jdbc.sql("UPDATE document SET channel = ?, route_source = ?, route_detail = ? WHERE id = ?")
        .param(channel).param(source).param(truncate(detail, 512)).param(id).update();
  }

  public void recordSend(String id, String transportMessageId, String receiptRef) {
    jdbc.sql("UPDATE document SET transport_message_id = ?, receipt_ref = COALESCE(?, receipt_ref), attempts = attempts + 1, last_error = NULL WHERE id = ?")
        .param(transportMessageId).param(receiptRef).param(id).update();
  }

  public void recordReceipt(String id, String receiptRef) {
    jdbc.sql("UPDATE document SET receipt_ref = ? WHERE id = ?").param(receiptRef).param(id).update();
  }

  public void recordFailure(String id, String error, OffsetDateTime nextAttemptAt) {
    jdbc.sql("UPDATE document SET attempts = attempts + 1, last_error = ?, next_attempt_at = ? WHERE id = ?")
        .param(truncate(error, 1024)).param(nextAttemptAt).param(id).update();
  }

  public void clearPayloadRef(String id) {
    jdbc.sql("UPDATE document SET payload_ref = NULL WHERE id = ?").param(id).update();
  }

  public void saveIssues(String id, List<StoredIssue> issues) {
    for (StoredIssue i : issues) {
      jdbc.sql("INSERT INTO validation_issue (document_id, severity, rule_id, location, message) VALUES (?, ?, ?, ?, ?)")
          .param(id).param(i.severity()).param(truncate(i.ruleId(), 128)).param(truncate(i.location(), 1024))
          .param(truncate(i.message(), 4000)).update();
    }
  }

  public List<StoredIssue> issues(String id) {
    return jdbc.sql("SELECT severity, rule_id, location, message FROM validation_issue WHERE document_id = ? ORDER BY id")
        .param(id)
        .query((rs, n) -> new StoredIssue(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
        .list();
  }

  public List<DocumentEvent> events(String id) {
    return jdbc.sql("SELECT * FROM document_event WHERE document_id = ? ORDER BY id").param(id)
        .query((rs, n) -> new DocumentEvent(
            rs.getLong("id"), rs.getString("document_id"),
            rs.getString("from_status") == null ? null : DocumentStatus.valueOf(rs.getString("from_status")),
            DocumentStatus.valueOf(rs.getString("to_status")), rs.getString("detail"), rs.getString("sha256"),
            rs.getObject("created_at", OffsetDateTime.class)))
        .list();
  }

  private static String truncate(String s, int max) {
    return s == null || s.length() <= max ? s : s.substring(0, max);
  }

  private static DocumentRecord map(ResultSet rs, int rowNum) throws SQLException {
    return new DocumentRecord(
        rs.getString("id"),
        rs.getString("tenant_id"),
        rs.getString("idempotency_key"),
        DocumentFormat.valueOf(rs.getString("format")),
        rs.getString("document_type"),
        rs.getString("invoice_number"),
        rs.getString("issue_date"),
        rs.getString("currency"),
        rs.getString("payable_amount"),
        rs.getString("sender_tax_id"),
        rs.getString("recipient_tax_id"),
        rs.getString("recipient_endpoint_id"),
        rs.getString("sha256"),
        rs.getLong("size_bytes"),
        rs.getString("payload_ref"),
        rs.getString("validation_artefacts"),
        DocumentStatus.valueOf(rs.getString("status")),
        rs.getString("channel"),
        rs.getString("route_source"),
        rs.getString("route_detail"),
        rs.getString("transport_message_id"),
        rs.getString("receipt_ref"),
        rs.getInt("attempts"),
        rs.getObject("next_attempt_at", OffsetDateTime.class),
        rs.getString("last_error"),
        rs.getObject("received_at", OffsetDateTime.class),
        rs.getObject("updated_at", OffsetDateTime.class),
        rs.getObject("delivered_at", OffsetDateTime.class));
  }
}
