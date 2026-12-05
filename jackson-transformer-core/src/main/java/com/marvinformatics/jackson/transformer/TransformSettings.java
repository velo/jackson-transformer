package com.marvinformatics.jackson.transformer;

import java.util.Arrays;
import java.util.List;

/// What the user configured, with every default defined here rather than in each build tool.
public record TransformSettings(
    String targetJackson,
    String classifier,
    String targetJacksonVersion,
    List<String> excludes,
    boolean jackson2Defaults,
    boolean failOnLinkError,
    boolean skipAll,
    boolean skipWithoutJackson) {

  /// A constant so the Maven plugin descriptor can show it.
  public static final String DEFAULT_FAIL_ON_LINK_ERROR = "true";

  public TransformSettings {
    targetJackson = blankToNull(targetJackson);
    classifier = blankToNull(classifier);
    targetJacksonVersion = blankToNull(targetJacksonVersion);
    excludes = List.copyOf(excludes);
  }

  public static TransformSettings createWithDefaults() {
    return builder().build();
  }

  public static Builder builder() {
    return new Builder();
  }

  public static List<String> splitCommaSeparatedNonBlank(String commaSeparated) {
    return commaSeparated == null
        ? List.of()
        : Arrays.stream(commaSeparated.split(","))
            .map(String::strip)
            .filter(e -> !e.isEmpty())
            .toList();
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }

  public static final class Builder {
    private String targetJackson;
    private String classifier;
    private String targetJacksonVersion;
    private List<String> excludes = List.of();
    private boolean jackson2Defaults;
    private boolean failOnLinkError = Boolean.parseBoolean(DEFAULT_FAIL_ON_LINK_ERROR);
    private boolean skipAll;
    private boolean skipWithoutJackson;

    private Builder() {}

    public Builder targetJackson(String targetJackson) {
      this.targetJackson = targetJackson;
      return this;
    }

    public Builder classifier(String classifier) {
      this.classifier = classifier;
      return this;
    }

    public Builder targetJacksonVersion(String targetJacksonVersion) {
      this.targetJacksonVersion = targetJacksonVersion;
      return this;
    }

    public Builder excludes(List<String> excludes) {
      this.excludes = excludes;
      return this;
    }

    public Builder jackson2Defaults(boolean jackson2Defaults) {
      this.jackson2Defaults = jackson2Defaults;
      return this;
    }

    public Builder failOnLinkError(boolean failOnLinkError) {
      this.failOnLinkError = failOnLinkError;
      return this;
    }

    public Builder skipAll(boolean skipAll) {
      this.skipAll = skipAll;
      return this;
    }

    public Builder skipWithoutJackson(boolean skipWithoutJackson) {
      this.skipWithoutJackson = skipWithoutJackson;
      return this;
    }

    public TransformSettings build() {
      return new TransformSettings(
          targetJackson,
          classifier,
          targetJacksonVersion,
          excludes,
          jackson2Defaults,
          failOnLinkError,
          skipAll,
          skipWithoutJackson);
    }
  }
}
