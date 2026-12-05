package com.marvinformatics.jackson.transformer;

import java.nio.file.Path;

public record TargetJackson(Direction direction, String classifier, String jacksonVersion) {

  public static TargetJackson of(Direction direction, String classifier, String jacksonVersion) {
    return new TargetJackson(
        direction,
        classifier == null ? direction.defaultClassifier() : classifier,
        jacksonVersion == null ? direction.readDefaultJacksonVersion() : jacksonVersion);
  }

  public Path resolveWorkDirectory(Path buildDirectory) {
    return buildDirectory.resolve("jackson-transformer").resolve(direction.defaultClassifier());
  }
}
