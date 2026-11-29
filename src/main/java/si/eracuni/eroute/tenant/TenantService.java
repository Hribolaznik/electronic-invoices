package si.eracuni.eroute.tenant;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import si.eracuni.eroute.common.Hashing;

/** Prototype authentication: API key per tenant. The plan's target is OAuth 2.0 client credentials. */
@Service
public class TenantService {
  private final JdbcClient jdbc;

  public TenantService(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<WebhookSettings> webhook(String tenantId) {
    return jdbc.sql("SELECT webhook_url, webhook_secret, webhook_cursor FROM tenant WHERE id = ? AND webhook_url IS NOT NULL")
        .param(tenantId)
        .query((rs, n) -> new WebhookSettings(rs.getString(1), rs.getString(2), rs.getLong(3)))
        .optional();
  }

  /** New subscriptions start at the current end of the event log, so a fresh webhook is not flooded with history. */
  public void setWebhook(String tenantId, String url, String secret) {
    Long head = jdbc.sql("SELECT COALESCE(MAX(id), 0) FROM document_event").query(Long.class).single();
    jdbc.sql("UPDATE tenant SET webhook_url = ?, webhook_secret = ?, webhook_cursor = ? WHERE id = ?")
        .param(url).param(secret).param(head).param(tenantId).update();
  }

  public void clearWebhook(String tenantId) {
    jdbc.sql("UPDATE tenant SET webhook_url = NULL, webhook_secret = NULL WHERE id = ?").param(tenantId).update();
  }

  public void advanceWebhookCursor(String tenantId, long eventId) {
    jdbc.sql("UPDATE tenant SET webhook_cursor = ? WHERE id = ? AND webhook_cursor < ?")
        .param(eventId).param(tenantId).param(eventId).update();
  }

  public java.util.List<String> tenantsWithWebhook() {
    return jdbc.sql("SELECT id FROM tenant WHERE webhook_url IS NOT NULL AND active = TRUE").query(String.class).list();
  }

  public Optional<Tenant> authenticate(String apiKey) {
    if (apiKey == null || apiKey.isBlank()) {
      return Optional.empty();
    }
    String hash = Hashing.sha256Hex(apiKey.getBytes(StandardCharsets.UTF_8));
    return jdbc.sql("SELECT id, name, tax_number FROM tenant WHERE api_key_hash = ? AND active = TRUE")
        .param(hash)
        .query((rs, n) -> new Tenant(rs.getString("id"), rs.getString("name"), rs.getString("tax_number")))
        .optional();
  }
}
