package si.eracuni.eroute.registration;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import si.eracuni.eroute.common.Hashing;
import si.eracuni.eroute.common.TaxNumbers;
import si.eracuni.eroute.common.UuidV7;
import si.eracuni.eroute.document.DocumentRepository;

/**
 * Self-registration of a company as a customer of the e-route provider.
 *
 * <p>Creates the tenant and a one-time-visible API key. If the company also wants to RECEIVE e-invoices through
 * us, it is added to our recipient registry (ZIERDED Art. 12(3)-(4): name, registration no., tax no. and receiving
 * standard are what gets published to UJP's list).
 *
 * <p>Prototype shortcuts, marked for production: the AJPES business-register check and e-mail confirmation are not
 * performed (status PENDING_VERIFICATION), and the account is usable at once so the flow can be tried end to end.
 */
@Service
public class RegistrationService {
  public static final String TERMS_VERSION = "2026-11";
  private static final Set<String> FORMATS = Set.of("ESLOG_2_0", "UBL_2_1", "CII_D16B");
  private static final SecureRandom RANDOM = new SecureRandom();

  private final JdbcClient jdbc;

  public RegistrationService(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  public record Registered(String registrationId, String tenantId, String companyName, String taxNumber,
      String apiKey, String verificationStatus, boolean listedAsRecipient) {}

  public static class RegistrationException extends RuntimeException {
    private final Map<String, String> fieldErrors;
    private final boolean conflict;

    RegistrationException(Map<String, String> fieldErrors, boolean conflict) {
      super("Registration rejected: " + fieldErrors);
      this.fieldErrors = fieldErrors;
      this.conflict = conflict;
    }

    public Map<String, String> fieldErrors() {
      return fieldErrors;
    }

    public boolean isConflict() {
      return conflict;
    }
  }

  @Transactional
  public Registered register(RegistrationRequest r) {
    Map<String, String> errors = validate(r);
    if (!errors.isEmpty()) {
      throw new RegistrationException(errors, false);
    }
    String tax = TaxNumbers.normalize(r.taxNumber());
    Integer existing = jdbc.sql("SELECT COUNT(*) FROM company_registration WHERE tax_number = ?").param(tax)
        .query(Integer.class).single();
    if (existing > 0) {
      throw new RegistrationException(Map.of("taxNumber", "A company with this tax number is already registered"), true);
    }

    String registrationId = UuidV7.generate().toString();
    String tenantId = "t-" + registrationId.replace("-", "").substring(0, 20);
    String apiKey = "ek_" + randomHex(24);
    var now = DocumentRepository.now();

    jdbc.sql("INSERT INTO tenant (id, name, tax_number, api_key_hash, active) VALUES (?, ?, ?, ?, TRUE)")
        .param(tenantId).param(r.companyName().trim()).param(tax)
        .param(Hashing.sha256Hex(apiKey.getBytes(StandardCharsets.UTF_8))).update();

    boolean receive = Boolean.TRUE.equals(r.receiveEinvoices());
    String format = receive ? r.receivingFormat() : null;
    jdbc.sql("""
        INSERT INTO company_registration (id, tenant_id, company_name, registration_number, tax_number,
          vat_registered, street, postal_code, city, contact_name, contact_email, contact_phone, receive_einvoices,
          receiving_format, terms_version, terms_accepted_at, verification_status, created_at)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING_VERIFICATION', ?)""")
        .param(registrationId).param(tenantId).param(r.companyName().trim()).param(r.registrationNumber().trim())
        .param(tax).param(Boolean.TRUE.equals(r.vatRegistered())).param(r.street().trim())
        .param(r.postalCode().trim()).param(r.city().trim()).param(r.contactName().trim())
        .param(r.contactEmail().trim()).param(blankToNull(r.contactPhone())).param(receive).param(format)
        .param(TERMS_VERSION).param(now).param(now).update();

    if (receive) {
      jdbc.sql("""
          INSERT INTO recipient_directory (source, tax_number, name, provider, receiving_format, peppol_participant)
          VALUES ('LOCAL', ?, ?, 'this platform', ?, NULL)""")
          .param(tax).param(r.companyName().trim()).param(format).update();
    }
    return new Registered(registrationId, tenantId, r.companyName().trim(), tax, apiKey, "PENDING_VERIFICATION",
        receive);
  }

  public List<Map<String, Object>> list() {
    return jdbc.sql("""
        SELECT id, company_name, tax_number, registration_number, city, receive_einvoices, receiving_format,
               verification_status, created_at
        FROM company_registration ORDER BY created_at DESC""")
        .query((rs, n) -> {
          Map<String, Object> m = new LinkedHashMap<>();
          m.put("id", rs.getString(1));
          m.put("companyName", rs.getString(2));
          m.put("taxNumber", rs.getString(3));
          m.put("registrationNumber", rs.getString(4));
          m.put("city", rs.getString(5));
          m.put("receiveEinvoices", rs.getBoolean(6));
          m.put("receivingFormat", rs.getString(7));
          m.put("verificationStatus", rs.getString(8));
          m.put("createdAt", rs.getObject(9, java.time.OffsetDateTime.class));
          return m;
        }).list();
  }

  static Map<String, String> validate(RegistrationRequest r) {
    Map<String, String> e = new LinkedHashMap<>();
    if (blank(r.companyName()) || r.companyName().trim().length() < 2) {
      e.put("companyName", "Enter the company's registered name");
    }
    if (blank(r.registrationNumber()) || !r.registrationNumber().trim().matches("\\d{7}(\\d{3})?")) {
      e.put("registrationNumber", "Registration number (matična številka) has 7 or 10 digits");
    }
    String tax = TaxNumbers.normalize(r.taxNumber());
    if (!TaxNumbers.isSlovenian(tax)) {
      e.put("taxNumber", "Tax number (davčna številka) has 8 digits, optionally prefixed with SI");
    } else if (!TaxNumbers.hasValidChecksum(tax)) {
      e.put("taxNumber", "This tax number has an invalid check digit");
    }
    if (blank(r.street())) {
      e.put("street", "Enter the street and house number");
    }
    if (blank(r.postalCode()) || !r.postalCode().trim().matches("\\d{4}")) {
      e.put("postalCode", "Slovenian postal codes have 4 digits");
    }
    if (blank(r.city())) {
      e.put("city", "Enter the city");
    }
    if (blank(r.contactName())) {
      e.put("contactName", "Enter a contact person");
    }
    if (blank(r.contactEmail()) || !r.contactEmail().trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
      e.put("contactEmail", "Enter a valid e-mail address");
    }
    if (Boolean.TRUE.equals(r.receiveEinvoices()) && (r.receivingFormat() == null || !FORMATS.contains(r.receivingFormat()))) {
      e.put("receivingFormat", "Choose the format you want to receive");
    }
    if (!Boolean.TRUE.equals(r.acceptTerms())) {
      e.put("acceptTerms", "You must accept the terms of service");
    }
    return e;
  }

  private static boolean blank(String s) {
    return s == null || s.isBlank();
  }

  private static String blankToNull(String s) {
    return blank(s) ? null : s.trim();
  }

  private static String randomHex(int bytes) {
    byte[] b = new byte[bytes];
    RANDOM.nextBytes(b);
    return HexFormat.of().formatHex(b);
  }

}
