package si.eracuni.eroute.tenant;

public record WebhookSettings(String url, String secret, long cursor) {}
