package si.eracuni.eroute.routing;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Prototype lookups backed by the recipient_directory table. Each is a seam for the real thing:
 * UJP register sync (UJPnet B2B), a live Peppol SML/SMP lookup (phoss SMP client), and the platform registry.
 */
public final class DirectoryLookups {
  private DirectoryLookups() {}

  abstract static class TableLookup implements RecipientLookup {
    private final JdbcClient jdbc;
    private final String source;
    private final Channel channel;

    TableLookup(JdbcClient jdbc, String source, Channel channel) {
      this.jdbc = jdbc;
      this.source = source;
      this.channel = channel;
    }

    @Override
    public Optional<RouteDecision> find(String taxNumber, String endpointId) {
      return jdbc.sql("""
          SELECT name, provider, receiving_format, peppol_participant FROM recipient_directory
          WHERE source = ? AND (tax_number = ? OR (peppol_participant IS NOT NULL AND peppol_participant = ?))
          ORDER BY id LIMIT 1""")
          .param(source).param(taxNumber).param(endpointId)
          .query((rs, n) -> new RouteDecision(channel, source, rs.getString(1), rs.getString(2), rs.getString(3),
              rs.getString(4)))
          .optional();
    }
  }

  @Component
  static class UjpRegisterLookup extends TableLookup {
    UjpRegisterLookup(JdbcClient jdbc) {
      super(jdbc, "UJP_REGISTER", Channel.UJP);
    }

    @Override public int order() {
      return 10;
    }
  }

  @Component
  static class PeppolSmpLookup extends TableLookup {
    PeppolSmpLookup(JdbcClient jdbc) {
      super(jdbc, "PEPPOL_SMP", Channel.PEPPOL);
    }

    @Override public int order() {
      return 20;
    }
  }

  @Component
  static class LocalRegistryLookup extends TableLookup {
    LocalRegistryLookup(JdbcClient jdbc) {
      super(jdbc, "LOCAL", Channel.LOCAL);
    }

    @Override public int order() {
      return 30;
    }
  }
}
