package si.eracuni.eroute.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import si.eracuni.eroute.api.ApiDtos.ErrorView;
import si.eracuni.eroute.ingestion.PayloadTooLargeException;

@RestControllerAdvice(assignableTypes = {DocumentController.class, IntegrationController.class})
public class ApiExceptionHandler {
  @ExceptionHandler(UnauthorizedException.class)
  public ResponseEntity<ErrorView> unauthorized() {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorView("UNAUTHORIZED", "Missing or unknown X-Api-Key"));
  }

  @ExceptionHandler(PayloadTooLargeException.class)
  public ResponseEntity<ErrorView> tooLarge(PayloadTooLargeException e) {
    return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(new ErrorView("PAYLOAD_TOO_LARGE", e.getMessage()));
  }
}
