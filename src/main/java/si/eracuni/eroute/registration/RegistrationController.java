package si.eracuni.eroute.registration;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import si.eracuni.eroute.registration.RegistrationService.RegistrationException;

/** Backs the registration page at /. The admin listing is protected by eroute.admin-key. */
@RestController
@RequestMapping("/api/v1/registrations")
public class RegistrationController {
  private final RegistrationService service;
  private final String adminKey;

  public RegistrationController(RegistrationService service,
      @org.springframework.beans.factory.annotation.Value("${eroute.admin-key:}") String adminKey) {
    this.service = service;
    this.adminKey = adminKey;
  }

  @PostMapping
  public ResponseEntity<RegistrationService.Registered> register(@RequestBody RegistrationRequest req) {
    return ResponseEntity.status(HttpStatus.CREATED).body(service.register(req));
  }

  @GetMapping
  public ResponseEntity<List<Map<String, Object>>> list(
      @RequestHeader(value = "X-Admin-Key", required = false) String key) {
    if (adminKey.isBlank() || !adminKey.equals(key)) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }
    return ResponseEntity.ok(service.list());
  }

  @ExceptionHandler(RegistrationException.class)
  public ResponseEntity<Map<String, Object>> rejected(RegistrationException e) {
    return ResponseEntity.status(e.isConflict() ? HttpStatus.CONFLICT : HttpStatus.UNPROCESSABLE_CONTENT)
        .body(Map.of("error", e.isConflict() ? "ALREADY_REGISTERED" : "INVALID", "fieldErrors", e.fieldErrors()));
  }
}
