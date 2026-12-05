package com.marvinformatics.jackson.transformer;

/// One reference in the transformed output that does not link against the target Jackson.
public record LinkProblem(
    Severity severity, Kind kind, String className, String location, String reference) {

  public enum Severity {
    ERROR,
    WARNING
  }

  public enum Kind {
    LEFTOVER_REFERENCE("still references the other Jackson major version"),
    MISSING_CLASS("class not found"),
    MISSING_METHOD("method not found"),
    MISSING_FIELD("field not found"),
    OVERRIDES_FINAL("overrides a final method"),
    UNIMPLEMENTED_ABSTRACT("does not implement abstract method"),
    UNVERIFIABLE("cannot be verified, a supertype is not on the classpath");

    private final String description;

    Kind(String description) {
      this.description = description;
    }

    public String description() {
      return description;
    }
  }

  LinkProblem downgraded() {
    return new LinkProblem(Severity.WARNING, kind, className, location, reference);
  }

  @Override
  public String toString() {
    var where = location == null ? "" : " in " + location;
    return severity
        + " "
        + className.replace('/', '.')
        + where
        + ": "
        + kind.description()
        + ": "
        + reference;
  }
}
