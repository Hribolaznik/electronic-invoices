package si.eracuni.eroute.common;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** All tunables of the prototype, bound from {@code eroute.*}. */
@ConfigurationProperties(prefix = "eroute")
public record EroutProperties(
    Ingestion ingestion,
    Storage storage,
    Validation validation,
    Dispatch dispatch,
    Retention retention,
    Ujp ujp,
    Peppol peppol) {

  public record Ingestion(long maxPayloadBytes) {}

  public record Storage(Path payloadDir) {}

  /** eslogXsd: optional path to the official GZS e-SLOG 2.0 XSD; if empty only built-in rules run. */
  public record Validation(Path eslogXsd, boolean peppolRulesForPeppolDocuments) {}

  public record Dispatch(
      int batchSize, int maxAttempts, Duration initialBackoff, Duration stuckAfter) {}

  public record Retention(boolean deletePayloadOnDelivery) {}

  /** UJP B2B web service for e-route providers. In the prototype this points at the built-in mock. */
  public record Ujp(String baseUrl, String providerId, Duration timeout) {}

  /** Peppol access point (C2). In the prototype this points at the built-in mock AS4 endpoint. */
  public record Peppol(String baseUrl, String senderParticipantScheme, Duration timeout) {}
}
