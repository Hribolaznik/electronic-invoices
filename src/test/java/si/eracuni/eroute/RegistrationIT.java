package si.eracuni.eroute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
    "server.port=18083",
    "spring.datasource.url=jdbc:h2:mem:registration;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
    "eroute.storage.payload-dir=target/test-payloads-registration",
    "eroute.admin-key=test-admin",
    "eroute.dispatch.poll-interval=100ms"})
class RegistrationIT {
  private final RestClient http = RestClient.builder().baseUrl("http://localhost:18083")
      .defaultStatusHandler(s -> true, (req, res) -> { }).build();

  private static Map<String, Object> company(String tax) {
    Map<String, Object> m = new HashMap<>();
    m.put("companyName", "Novo Podjetje d.o.o.");
    m.put("registrationNumber", "9876543000");
    m.put("taxNumber", tax);
    m.put("vatRegistered", true);
    m.put("street", "Celovška cesta 100");
    m.put("postalCode", "1000");
    m.put("city", "Ljubljana");
    m.put("contactName", "Ana Novak");
    m.put("contactEmail", "ana@example.invalid");
    m.put("receiveEinvoices", true);
    m.put("receivingFormat", "UBL_2_1");
    m.put("acceptTerms", true);
    return m;
  }

  @SuppressWarnings("unchecked")
  private ResponseEntity<Map<String, Object>> register(Map<String, Object> body) {
    return (ResponseEntity<Map<String, Object>>) (ResponseEntity<?>) http.post().uri("/api/v1/registrations")
        .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toEntity(Map.class);
  }

  @Test
  void registrationPageIsServed() {
    String html = http.get().uri("/").retrieve().body(String.class);
    assertThat(html).contains("Registracija podjetja").contains("/api/v1/registrations");
  }

  @Test
  @SuppressWarnings("unchecked")
  void registeredCompanyCanSendWithItsKeyAndIsListedAsRecipient() throws Exception {
    var res = register(company("SI 9990 0017"));
    // 99900017 is in the demo UJP register but not registered with us yet, so it can register
    assertThat(res.getStatusCode().value()).as("%s", res.getBody()).isEqualTo(201);
    String key = (String) res.getBody().get("apiKey");
    assertThat(key).startsWith("ek_");
    assertThat(res.getBody()).containsEntry("taxNumber", "99900017").containsEntry("listedAsRecipient", true)
        .containsEntry("verificationStatus", "PENDING_VERIFICATION");

    // the new key works and only accepts invoices issued by this company
    String xml = new String(ApiClient.sample("eslog-to-local-recipient.xml"), StandardCharsets.UTF_8)
        .replace("<D_1154>SI12345679</D_1154>", "<D_1154>SI99900017</D_1154>");
    ApiClient api = new ApiClient(18083);
    var sent = api.submit(xml.getBytes(StandardCharsets.UTF_8), key, null);
    assertThat(sent.getStatusCode().value()).as("%s", sent.getBody()).isEqualTo(202);
    assertThat(api.submit(ApiClient.sample("eslog-to-local-recipient.xml"), key, null).getStatusCode().value())
        .isEqualTo(422);
    String id = (String) sent.getBody().get("id");
    await().atMost(Duration.ofSeconds(10)).until(() -> "DELIVERED".equals(
        http.get().uri("/api/v1/documents/{id}", id).header("X-Api-Key", key).retrieve().body(Map.class).get("status")));

    // the admin listing shows it; requires the admin key
    assertThat(http.get().uri("/api/v1/registrations").retrieve().toBodilessEntity().getStatusCode().value()).isEqualTo(401);
    List<Map<String, Object>> list = http.get().uri("/api/v1/registrations").header("X-Admin-Key", "test-admin")
        .retrieve().body(List.class);
    assertThat(list).anyMatch(r -> "99900017".equals(r.get("taxNumber")));
  }

  @Test
  @SuppressWarnings("unchecked")
  void invalidInputIsReportedPerField() {
    Map<String, Object> bad = company("SI12345678");
    bad.put("postalCode", "10");
    bad.put("acceptTerms", false);
    bad.put("contactEmail", "nope");
    var res = register(bad);
    assertThat(res.getStatusCode().value()).isEqualTo(422);
    assertThat((Map<String, String>) res.getBody().get("fieldErrors"))
        .containsKeys("taxNumber", "postalCode", "acceptTerms", "contactEmail");
  }

  @Test
  void sameTaxNumberCannotRegisterTwice() {
    assertThat(register(company("SI12345679")).getStatusCode().value()).isEqualTo(409); // demo tenant
    assertThat(register(company("31415920")).getStatusCode().value()).isEqualTo(201);
    assertThat(register(company("31415920")).getStatusCode().value()).isEqualTo(409);
  }
}
