package si.eracuni.eroute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** The API surface an accounting program uses around "send invoice". */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
    "server.port=18082",
    "spring.datasource.url=jdbc:h2:mem:integration;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
    "eroute.storage.payload-dir=target/test-payloads-integration",
    "eroute.mock.delivery-delay=200ms",
    "eroute.mock.approval-delay=200ms",
    "eroute.dispatch.poll-interval=100ms",
    "eroute.dispatch.delivery-poll-interval=200ms",
    "eroute.webhook.poll-interval=200ms"})
class AccountingIntegrationIT {
  private final ApiClient api = new ApiClient(18082);

  @Test
  void recipientLookupTellsWhetherAndHowABuyerReceives() {
    Map<String, Object> ujp = api.getJson("/api/v1/recipients/SI55512348").getBody();
    assertThat(ujp).containsEntry("canReceive", true).containsEntry("channel", "UJP")
        .containsEntry("receivingFormat", "ESLOG_2_0");
    Map<String, Object> peppol = api.getJson("/api/v1/recipients/77788893").getBody();
    assertThat(peppol).containsEntry("channel", "PEPPOL").containsEntry("peppolParticipant", "9949:SI77788893");
    assertThat(api.getJson("/api/v1/recipients/31415920").getBody()).containsEntry("canReceive", false);
  }

  @Test
  void validateOnlyStoresNothing() throws Exception {
    int before = api.getList("/mock/accounting/webhook").size();
    var ok = api.postXml("/api/v1/documents/validate", ApiClient.sample("ubl-peppol-invoice.xml"));
    assertThat(ok.getStatusCode().value()).isEqualTo(200);
    assertThat(ok.getBody()).containsEntry("valid", true).containsEntry("invoiceNumber", "2026-UBL-0001");
    var bad = api.postXml("/api/v1/documents/validate", ApiClient.sample("eslog-invalid.xml"));
    assertThat(bad.getStatusCode().value()).isEqualTo(422);
    assertThat(bad.getBody()).containsEntry("valid", false);
    var page = api.getJson("/api/v1/events?after=0&limit=1000").getBody();
    assertThat((List<?>) page.get("events")).noneMatch(e -> "2026-UBL-0001".equals(((Map<?, ?>) e).get("invoiceNumber")));
    assertThat(api.getList("/mock/accounting/webhook")).hasSize(before);
  }

  @Test
  @SuppressWarnings("unchecked")
  void fullAccountingFlowWithWebhookFeedReceiptAndPayload() throws Exception {
    var hook = api.putJson("/api/v1/webhook",
        Map.of("url", "http://localhost:18082/mock/accounting/webhook", "secret", "s3cret"));
    assertThat(hook.getStatusCode().value()).isEqualTo(200);
    assertThat(hook.getBody()).containsEntry("signed", true);

    byte[] xml = new String(ApiClient.sample("eslog-to-ujp-recipient.xml"), StandardCharsets.UTF_8)
        .replace("2026-ESLOG-0001", "2026-ESLOG-ACC1").getBytes(StandardCharsets.UTF_8);
    String id = (String) api.submit(xml).getBody().get("id");

    // before delivery: no receipt yet, original XML retrievable
    assertThat(api.getJson("/api/v1/documents/" + id + "/receipt").getStatusCode().value()).isEqualTo(404);

    await().atMost(Duration.ofSeconds(15)).until(() -> api.getList("/mock/accounting/webhook").stream()
        .anyMatch(r -> id.equals(((Map<String, Object>) r.get("event")).get("documentId"))
            && "APPROVED".equals(((Map<String, Object>) r.get("event")).get("status"))));

    List<Map<String, Object>> pushes = api.getList("/mock/accounting/webhook").stream()
        .filter(r -> id.equals(((Map<String, Object>) r.get("event")).get("documentId"))).toList();
    assertThat(pushes).extracting(r -> ((Map<String, Object>) r.get("event")).get("status"))
        .containsExactly("RECEIVED", "VALIDATED", "DISPATCHING", "SENT", "DELIVERED", "APPROVED");
    assertThat(pushes).allSatisfy(r -> assertThat((String) r.get("signature")).startsWith("sha256="));

    Map<String, Object> receipt = api.getJson("/api/v1/documents/" + id + "/receipt").getBody();
    assertThat(receipt).containsEntry("invoiceNumber", "2026-ESLOG-ACC1").containsEntry("channel", "UJP");
    assertThat((String) receipt.get("receiptRef")).startsWith("RCPT-");

    // payload deleted after delivery
    assertThat(api.getBytes("/api/v1/documents/" + id + "/payload").getStatusCode().value()).isEqualTo(410);

    // polling feed: everything after the cursor, then nothing new
    Map<String, Object> page = api.getJson("/api/v1/events?after=0").getBody();
    List<Map<String, Object>> events = (List<Map<String, Object>>) page.get("events");
    assertThat(events).anyMatch(e -> id.equals(e.get("documentId")) && "APPROVED".equals(e.get("status")));
    long next = ((Number) page.get("nextAfter")).longValue();
    assertThat((List<?>) api.getJson("/api/v1/events?after=" + next).getBody().get("events")).isEmpty();
  }

  @Test
  void invalidDocumentPayloadStaysRetrievable() throws Exception {
    byte[] xml = ApiClient.sample("eslog-invalid.xml");
    String id = (String) api.submit(xml).getBody().get("id");
    var res = api.getBytes("/api/v1/documents/" + id + "/payload");
    assertThat(res.getStatusCode().value()).isEqualTo(200);
    assertThat(res.getBody()).isEqualTo(xml);
  }
}
