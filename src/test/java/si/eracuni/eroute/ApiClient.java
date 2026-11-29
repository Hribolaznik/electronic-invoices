package si.eracuni.eroute;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

/** Tiny HTTP client for the tests: talks to the running app exactly like an ERP would. */
class ApiClient {
  static final String KEY = "demo-key-123";
  private final RestClient http;

  ApiClient(int port) {
    this.http = RestClient.builder().baseUrl("http://localhost:" + port)
        .defaultStatusHandler(s -> true, (req, res) -> { }).build();
  }

  static byte[] sample(String name) throws Exception {
    return Files.readAllBytes(Path.of("samples", name));
  }

  @SuppressWarnings("unchecked")
  ResponseEntity<Map<String, Object>> submit(byte[] xml, String apiKey, String idempotencyKey) {
    var req = http.post().uri("/api/v1/documents").contentType(MediaType.APPLICATION_XML).body(xml);
    if (apiKey != null) {
      req = req.header("X-Api-Key", apiKey);
    }
    if (idempotencyKey != null) {
      req = req.header("Idempotency-Key", idempotencyKey);
    }
    return (ResponseEntity<Map<String, Object>>) (ResponseEntity<?>) req.retrieve().toEntity(Map.class);
  }

  ResponseEntity<Map<String, Object>> submit(byte[] xml) {
    return submit(xml, KEY, null);
  }

  @SuppressWarnings("unchecked")
  Map<String, Object> get(String id) {
    return http.get().uri("/api/v1/documents/{id}", id).header("X-Api-Key", KEY).retrieve().body(Map.class);
  }

  @SuppressWarnings("unchecked")
  List<Map<String, Object>> events(String id) {
    return http.get().uri("/api/v1/documents/{id}/events", id).header("X-Api-Key", KEY).retrieve().body(List.class);
  }

  @SuppressWarnings("unchecked")
  ResponseEntity<Map<String, Object>> getJson(String path) {
    return (ResponseEntity<Map<String, Object>>) (ResponseEntity<?>) http.get().uri(path).header("X-Api-Key", KEY)
        .retrieve().toEntity(Map.class);
  }

  ResponseEntity<byte[]> getBytes(String path) {
    return http.get().uri(path).header("X-Api-Key", KEY).retrieve().toEntity(byte[].class);
  }

  @SuppressWarnings("unchecked")
  ResponseEntity<Map<String, Object>> postXml(String path, byte[] xml) {
    return (ResponseEntity<Map<String, Object>>) (ResponseEntity<?>) http.post().uri(path).header("X-Api-Key", KEY)
        .contentType(MediaType.APPLICATION_XML).body(xml).retrieve().toEntity(Map.class);
  }

  @SuppressWarnings("unchecked")
  ResponseEntity<Map<String, Object>> putJson(String path, Map<String, ?> body) {
    return (ResponseEntity<Map<String, Object>>) (ResponseEntity<?>) http.put().uri(path).header("X-Api-Key", KEY)
        .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toEntity(Map.class);
  }

  @SuppressWarnings("unchecked")
  List<Map<String, Object>> getList(String path) {
    return http.get().uri(path).retrieve().body(List.class);
  }

  String status(String id) {
    return (String) get(id).get("status");
  }
}
