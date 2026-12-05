package com.marvinformatics.jackson.transformer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/// What the user configured, with every default defined here rather than in each build tool.
public record TransformSettings(
    String to,
    String classifier,
    String jacksonVersion,
    List<String> excludes,
    boolean jackson2Defaults,
    boolean failOnLinkError,
    boolean skip,
    boolean skipTests,
    boolean skipWithoutJackson,
    List<String> includes,
    List<String> testExcludes,
    String argLine) {

  /// The `failOnLinkError` default, as a constant so the Maven plugin descriptor can show it.
  public static final String FAIL_ON_LINK_ERROR = "true";

  public TransformSettings {
    to = blankToNull(to);
    classifier = blankToNull(classifier);
    jacksonVersion = blankToNull(jacksonVersion);
    excludes = List.copyOf(excludes);
    includes = List.copyOf(includes);
    testExcludes = List.copyOf(testExcludes);
    argLine = argLine == null ? "" : argLine.trim();
  }

  public static TransformSettings defaults() {
    return builder().build();
  }

  public static Builder builder() {
    return new Builder();
  }

  public static List<String> split(String commaSeparated) {
    return commaSeparated == null
        ? List.of()
        : Arrays.stream(commaSeparated.split(","))
            .map(String::strip)
            .filter(e -> !e.isEmpty())
            .toList();
  }

  public static String defaultJacksonVersion(Direction direction) {
    try (var in = TransformSettings.class.getResourceAsStream("jackson-versions.properties")) {
      var versions = new Properties();
      versions.load(in);
      return versions.getProperty(direction.defaultClassifier() + ".version");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }

  public static final class Builder {
    private String to;
    private String classifier;
    private String jacksonVersion;
    private List<String> excludes = List.of();
    private boolean jackson2Defaults;
    private boolean failOnLinkError = Boolean.parseBoolean(FAIL_ON_LINK_ERROR);
    private boolean skip;
    private boolean skipTests;
    private boolean skipWithoutJackson;
    private List<String> includes = List.of();
    private List<String> testExcludes = List.of();
    private String argLine;

    private Builder() {}

    public Builder to(String to) {
      this.to = to;
      return this;
    }

    public Builder classifier(String classifier) {
      this.classifier = classifier;
      return this;
    }

    public Builder jacksonVersion(String jacksonVersion) {
      this.jacksonVersion = jacksonVersion;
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

    public Builder skip(boolean skip) {
      this.skip = skip;
      return this;
    }

    public Builder skipTests(boolean skipTests) {
      this.skipTests = skipTests;
      return this;
    }

    public Builder skipWithoutJackson(boolean skipWithoutJackson) {
      this.skipWithoutJackson = skipWithoutJackson;
      return this;
    }

    public Builder includes(List<String> includes) {
      this.includes = includes;
      return this;
    }

    public Builder testExcludes(List<String> testExcludes) {
      this.testExcludes = testExcludes;
      return this;
    }

    public Builder argLine(String argLine) {
      this.argLine = argLine;
      return this;
    }

    public TransformSettings build() {
      return new TransformSettings(
          to,
          classifier,
          jacksonVersion,
          excludes,
          jackson2Defaults,
          failOnLinkError,
          skip,
          skipTests,
          skipWithoutJackson,
          includes,
          testExcludes,
          argLine);
    }
  }
}
