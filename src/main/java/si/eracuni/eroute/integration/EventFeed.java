package si.eracuni.eroute.integration;

import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class EventFeed {
  private final JdbcClient jdbc;

  public EventFeed(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public List<StatusEvent> after(String tenantId, long afterId, int limit) {
    return jdbc.sql("""
        SELECT e.id, e.document_id, d.invoice_number, d.recipient_tax_id, e.from_status, e.to_status, e.detail,
               d.receipt_ref, e.sha256, e.created_at
        FROM document_event e JOIN document d ON d.id = e.document_id
        WHERE d.tenant_id = ? AND e.id > ?
        ORDER BY e.id LIMIT ?""")
        .param(tenantId).param(afterId).param(limit)
        .query((rs, n) -> new StatusEvent(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
            rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
            rs.getObject(10, OffsetDateTime.class)))
        .list();
  }
}
