package si.eracuni.eroute.integration;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;
import si.eracuni.eroute.tenant.TenantService;

/**
 * Pushes every status change to the tenant's webhook, in order, at least once. The cursor only advances after a
 * 2xx, so an unreachable accounting program simply catches up later. Each POST carries
 * X-Eroute-Signature: sha256=HMAC(secret, body) so the receiver can verify it came from us.
 */
@Component
@ConditionalOnProperty(name = "eroute.dispatch.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class WebhookDispatcher {
  private static final Logger log = LoggerFactory.getLogger(WebhookDispatcher.class);

  private final TenantService tenants;
  private final EventFeed feed;
  private final JsonMapper json = JsonMapper.builder().build();
  private final RestClient http;

  public WebhookDispatcher(TenantService tenants, EventFeed feed) {
    this.tenants = tenants;
    this.feed = feed;
    var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
    factory.setReadTimeout(Duration.ofSeconds(10));
    this.http = RestClient.builder().requestFactory(factory).build();
  }

  @Scheduled(fixedDelayString = "${eroute.webhook.poll-interval:1s}")
  public void deliver() {
    for (String tenantId : tenants.tenantsWithWebhook()) {
      var hook = tenants.webhook(tenantId).orElse(null);
      if (hook == null) {
        continue;
      }
      for (StatusEvent e : feed.after(tenantId, hook.cursor(), 100)) {
        try {
          byte[] body = json.writeValueAsBytes(e);
          var req = http.post().uri(hook.url()).contentType(MediaType.APPLICATION_JSON)
              .header("X-Eroute-Event-Id", Long.toString(e.eventId()));
          if (hook.secret() != null && !hook.secret().isBlank()) {
            req = req.header("X-Eroute-Signature", "sha256=" + hmac(hook.secret(), body));
          }
          req.body(body).retrieve().toBodilessEntity();
          tenants.advanceWebhookCursor(tenantId, e.eventId());
        } catch (Exception ex) {
          log.warn("Webhook for tenant {} failed at event {}: {}", tenantId, e.eventId(), ex.getMessage());
          break; // keep order: retry from this event next round
        }
      }
    }
  }

  static String hmac(String secret, byte[] body) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
    return HexFormat.of().formatHex(mac.doFinal(body));
  }
}
