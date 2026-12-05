package com.marvinformatics.jackson.transformer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Properties;

/// Which Jackson major version the transformed bytecode targets.
public enum Direction {
  TO_JACKSON_3(
      "jackson3",
      List.of("tools/jackson/"),
      List.of("com/fasterxml/jackson/"),
      List.of("com/fasterxml/jackson/annotation/")),
  TO_JACKSON_2("jackson2", List.of("com/fasterxml/jackson/"), List.of("tools/jackson/"), List.of());

  private final String classifier;
  private final List<String> targetPrefixes;
  private final List<String> sourcePrefixes;
  private final List<String> sharedPrefixes;

  Direction(
      String classifier,
      List<String> targetPrefixes,
      List<String> sourcePrefixes,
      List<String> sharedPrefixes) {
    this.classifier = classifier;
    this.targetPrefixes = targetPrefixes;
    this.sourcePrefixes = sourcePrefixes;
    this.sharedPrefixes = sharedPrefixes;
  }

  /// Parses `3`, `2`, `jackson3` or `jackson2`.
  public static Direction of(String target) {
    return switch (target.toLowerCase().replace("jackson", "")) {
      case "3" -> TO_JACKSON_3;
      case "2" -> TO_JACKSON_2;
      default -> throw new IllegalArgumentException("Unknown Jackson target: " + target);
    };
  }

  public String defaultClassifier() {
    return classifier;
  }

  public String readDefaultJacksonVersion() {
    try (var versionsResource =
        Direction.class.getResourceAsStream("jackson-versions.properties")) {
      var versions = new Properties();
      versions.load(versionsResource);
      return versions.getProperty(classifier + ".version");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  boolean isShared(String internalName) {
    return sharedPrefixes.stream().anyMatch(internalName::startsWith);
  }

  /// Types the output may legitimately reference and that must link.
  boolean isTargetJackson(String internalName) {
    return isShared(internalName) || targetPrefixes.stream().anyMatch(internalName::startsWith);
  }

  /// Types of the Jackson version being migrated away from.
  boolean isSourceJackson(String internalName) {
    return !isShared(internalName) && sourcePrefixes.stream().anyMatch(internalName::startsWith);
  }
}
