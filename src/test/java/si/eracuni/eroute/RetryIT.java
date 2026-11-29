package si.eracuni.eroute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** The mock UJP answers 503 to the first two sends; the dispatcher backs off and succeeds on attempt 3. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
    "server.port=18081",
    "spring.datasource.url=jdbc:h2:mem:retry;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
    "eroute.storage.payload-dir=target/test-payloads-retry",
    "eroute.mock.fail-first-sends=2",
    "eroute.mock.delivery-delay=200ms",
    "eroute.mock.approval-delay=200ms",
    "eroute.dispatch.initial-backoff=200ms",
    "eroute.dispatch.poll-interval=100ms",
    "eroute.dispatch.delivery-poll-interval=200ms"})
class RetryIT {
  @Test
  void transientUjpOutageIsRetriedWithBackoff() throws Exception {
    ApiClient api = new ApiClient(18081);
    String id = (String) api.submit(ApiClient.sample("eslog-to-ujp-recipient.xml")).getBody().get("id");
    await().atMost(Duration.ofSeconds(20)).until(() -> "APPROVED".equals(api.status(id)));
    assertThat(api.events(id)).extracting(e -> (String) e.get("detail"))
        .anySatisfy(d -> assertThat(d).startsWith("Attempt 1 failed"))
        .anySatisfy(d -> assertThat(d).startsWith("Attempt 2 failed"));
  }
}
