package si.eracuni.eroute.common;

/** Helpers for Slovenian tax numbers (davčna številka, 8 digits, mod-11 check digit) and "SI" VAT IDs. */
public final class TaxNumbers {
  private TaxNumbers() {}

  /** Strips spaces and an optional "SI" prefix: "SI 1234 5679" becomes "12345679". Foreign IDs are returned upper-cased. */
  public static String normalize(String raw) {
    if (raw == null) {
      return null;
    }
    String s = raw.replaceAll("\\s", "").toUpperCase();
    if (s.startsWith("SI") && s.length() == 10) {
      s = s.substring(2);
    }
    return s.isEmpty() ? null : s;
  }

  public static boolean isSlovenian(String normalized) {
    return normalized != null && normalized.matches("\\d{8}");
  }

  public static boolean hasValidChecksum(String normalized) {
    if (!isSlovenian(normalized)) {
      return false;
    }
    int[] w = {8, 7, 6, 5, 4, 3, 2};
    int sum = 0;
    for (int i = 0; i < 7; i++) {
      sum += (normalized.charAt(i) - '0') * w[i];
    }
    int c = 11 - (sum % 11);
    if (c == 11) {
      return false;
    }
    if (c == 10) {
      c = 0;
    }
    return c == normalized.charAt(7) - '0';
  }
}
