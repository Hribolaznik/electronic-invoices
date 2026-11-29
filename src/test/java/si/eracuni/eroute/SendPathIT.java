package si.eracuni.eroute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** End-to-end: REST intake -> validation -> routing -> transport (mock UJP / mock Peppol / local) -> status. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
    "server.port=18080",
    "spring.datasource.url=jdbc:h2:mem:sendpath;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
    "eroute.storage.payload-dir=target/test-payloads",
    "eroute.mock.delivery-delay=300ms",
    "eroute.mock.approval-delay=300ms",
    "eroute.dispatch.delivery-poll-interval=200ms",
    "eroute.dispatch.poll-interval=100ms"})
class SendPathIT {
  private ApiClient api;

  @BeforeEach
  void setUp() {
    api = new ApiClient(18080);
  }

  private static String id(Map<String, Object> body) {
    return (String) body.get("id");
  }

  @Test
  void eslogToUjpRecipientIsSentDeliveredAndApproved() throws Exception {
    var res = api.submit(ApiClient.sample("eslog-to-ujp-recipient.xml"));
    assertThat(res.getStatusCode().value()).isEqualTo(202);
    Map<String, Object> body = res.getBody();
    assertThat(body.get("status")).isEqualTo("VALIDATED");
    assertThat(body.get("format")).isEqualTo("ESLOG_2_0");
    assertThat(body.get("invoiceNumber")).isEqualTo("2026-ESLOG-0001");
    assertThat(body.get("recipientTaxId")).isEqualTo("55512348");
    assertThat((String) body.get("sha256")).hasSize(64);
    // UUIDv7: version nibble is 7
    assertThat(id(body).charAt(14)).isEqualTo('7');

    String id = id(body);
    await().atMost(Duration.ofSeconds(15)).until(() -> "APPROVED".equals(api.status(id)));

    Map<String, Object> doc = api.get(id);
    assertThat(doc.get("channel")).isEqualTo("UJP");
    assertThat((String) doc.get("transportMessageId")).startsWith("UJP-");
    assertThat((String) doc.get("receiptRef")).startsWith("RCPT-");
    assertThat(doc.get("payloadStored")).isEqualTo(false); // deleted after delivery (Art. 18(3))

    List<String> path = api.events(id).stream().map(e -> (String) e.get("to")).toList();
    assertThat(path).containsExactly("RECEIVED", "VALIDATED", "DISPATCHING", "SENT", "DELIVERED", "APPROVED");
    assertThat(api.events(id)).allSatisfy(e -> assertThat(e.get("sha256")).isEqualTo(body.get("sha256")));
  }

  @Test
  void peppolUblInvoicePassesCenAndPeppolRulesAndIsDeliveredOverAs4() throws Exception {
    var res = api.submit(ApiClient.sample("ubl-peppol-invoice.xml"));
    assertThat(res.getStatusCode().value())
        .as("issues: %s", res.getBody().get("issues")).isEqualTo(202);
    assertThat((String) res.getBody().get("validationArtefacts")).contains("en16931").contains("peppol");
    String id = id(res.getBody());
    await().atMost(Duration.ofSeconds(15)).until(() -> "DELIVERED".equals(api.status(id)));
    Map<String, Object> doc = api.get(id);
    assertThat(doc.get("channel")).isEqualTo("PEPPOL");
    assertThat((String) doc.get("receiptRef")).startsWith("AS4-RCPT-");
  }

  @Test
  void localRecipientIsDeliveredInternally() throws Exception {
    String id = id(api.submit(ApiClient.sample("eslog-to-local-recipient.xml")).getBody());
    await().atMost(Duration.ofSeconds(10)).until(() -> "DELIVERED".equals(api.status(id)));
    assertThat(api.get(id).get("channel")).isEqualTo("LOCAL");
  }

  @Test
  void recipientRejectionIsReported() throws Exception {
    String id = id(api.submit(ApiClient.sample("eslog-rejected-by-recipient.xml")).getBody());
    await().atMost(Duration.ofSeconds(15)).until(() -> "REJECTED".equals(api.status(id)));
  }

  @Test
  void unknownRecipientFailsAsUnroutable() throws Exception {
    String id = id(api.submit(ApiClient.sample("eslog-unknown-recipient.xml")).getBody());
    await().atMost(Duration.ofSeconds(10)).until(() -> "FAILED".equals(api.status(id)));
    assertThat((String) api.get(id).get("lastError")).contains("No route");
  }

  @Test
  @SuppressWarnings("unchecked")
  void invalidEslogIsRejectedWithMachineReadableErrors() throws Exception {
    var res = api.submit(ApiClient.sample("eslog-invalid.xml"));
    assertThat(res.getStatusCode().value()).isEqualTo(422);
    assertThat(res.getBody().get("status")).isEqualTo("INVALID");
    List<Map<String, Object>> issues = (List<Map<String, Object>>) res.getBody().get("issues");
    assertThat(issues).extracting(i -> i.get("ruleId"))
        .contains("SI-ESLOG-PROTO-14", "SI-ESLOG-PROTO-17");
  }

  @Test
  @SuppressWarnings("unchecked")
  void ublBreakingCenRulesIsRejected() throws Exception {
    String xml = new String(ApiClient.sample("ubl-peppol-invoice.xml"), StandardCharsets.UTF_8)
        .replace("<cbc:PayableAmount currencyID=\"EUR\">122.00</cbc:PayableAmount>",
            "<cbc:PayableAmount currencyID=\"EUR\">999.00</cbc:PayableAmount>");
    var res = api.submit(xml.getBytes(StandardCharsets.UTF_8));
    assertThat(res.getStatusCode().value()).isEqualTo(422);
    List<Map<String, Object>> issues = (List<Map<String, Object>>) res.getBody().get("issues");
    assertThat(issues).extracting(i -> i.get("ruleId")).contains("BR-CO-16");
  }

  @Test
  @SuppressWarnings("unchecked")
  void invoiceFromSomeoneElsesTaxNumberIsRefused() throws Exception {
    String xml = new String(ApiClient.sample("eslog-to-ujp-recipient.xml"), StandardCharsets.UTF_8)
        .replace("<D_1154>SI12345679</D_1154>", "<D_1154>SI55512348</D_1154>");
    var res = api.submit(xml.getBytes(StandardCharsets.UTF_8));
    assertThat(res.getStatusCode().value()).isEqualTo(422);
    assertThat((List<Map<String, Object>>) res.getBody().get("issues"))
        .extracting(i -> i.get("ruleId")).contains("SENDER-NOT-VERIFIED");
  }

  @Test
  void resubmittingTheSameBytesReturnsTheOriginalDocument() throws Exception {
    byte[] xml = new String(ApiClient.sample("eslog-to-local-recipient.xml"), StandardCharsets.UTF_8)
        .replace("2026-ESLOG-0002", "2026-ESLOG-DUP").getBytes(StandardCharsets.UTF_8);
    var first = api.submit(xml);
    var second = api.submit(xml);
    assertThat(first.getStatusCode().value()).isEqualTo(202);
    assertThat(second.getStatusCode().value()).isEqualTo(200);
    assertThat(second.getBody().get("duplicate")).isEqualTo(true);
    assertThat(id(second.getBody())).isEqualTo(id(first.getBody()));
  }

  @Test
  void idempotencyKeyReturnsTheOriginalDocument() throws Exception {
    byte[] xml = new String(ApiClient.sample("eslog-to-local-recipient.xml"), StandardCharsets.UTF_8)
        .replace("2026-ESLOG-0002", "2026-ESLOG-IDEM").getBytes(StandardCharsets.UTF_8);
    var first = api.submit(xml, ApiClient.KEY, "erp-batch-7-doc-1");
    var second = api.submit(ApiClient.sample("eslog-to-ujp-recipient.xml"), ApiClient.KEY, "erp-batch-7-doc-1");
    assertThat(second.getStatusCode().value()).isEqualTo(200);
    assertThat(id(second.getBody())).isEqualTo(id(first.getBody()));
  }

  @Test
  void missingApiKeyIsUnauthorized() throws Exception {
    assertThat(api.submit(ApiClient.sample("eslog-to-ujp-recipient.xml"), null, null).getStatusCode().value())
        .isEqualTo(401);
    assertThat(api.submit(ApiClient.sample("eslog-to-ujp-recipient.xml"), "wrong", null).getStatusCode().value())
        .isEqualTo(401);
  }

  @Test
  @SuppressWarnings("unchecked")
  void xxeAttemptIsRefused() {
    String xxe = """
        <?xml version="1.0"?>
        <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
        <Invoice xmlns="urn:eslog:2.00"><M_INVOIC>&xxe;</M_INVOIC></Invoice>""";
    var res = api.submit(xxe.getBytes(StandardCharsets.UTF_8));
    assertThat(res.getStatusCode().value()).isEqualTo(422);
    assertThat((List<Map<String, Object>>) res.getBody().get("issues"))
        .extracting(i -> i.get("ruleId")).containsExactly("XML-WELLFORMED");
  }
}
