package si.eracuni.eroute.mock;

import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Behaviour of the built-in mock UJP hub and mock Peppol access point.
 *
 * @param failFirstSends the first N UJP sends answer 503, to exercise the retry path
 * @param rejectingRecipients recipient tax numbers whose invoices the mock "recipient" rejects after delivery
 */
@ConfigurationProperties(prefix = "eroute.mock")
public record MockProperties(
    boolean enabled, Duration deliveryDelay, Duration approvalDelay, int failFirstSends,
    Set<String> rejectingRecipients) {}
