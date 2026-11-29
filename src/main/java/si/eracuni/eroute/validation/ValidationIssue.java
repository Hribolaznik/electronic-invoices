package si.eracuni.eroute.validation;

public record ValidationIssue(Severity severity, String ruleId, String location, String message) {
  public enum Severity { ERROR, WARNING }

  public static ValidationIssue error(String ruleId, String location, String message) {
    return new ValidationIssue(Severity.ERROR, ruleId, location, message);
  }

  public static ValidationIssue warning(String ruleId, String location, String message) {
    return new ValidationIssue(Severity.WARNING, ruleId, location, message);
  }
}
