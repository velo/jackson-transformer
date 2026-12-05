package com.marvinformatics.jackson.transformer;

import java.nio.file.Path;

/// The decided direction with the classifier and Jackson version the build uses for it.
public record Target(Direction direction, String classifier, String jacksonVersion) {

  public Path workDirectory(Path buildDirectory) {
    return buildDirectory.resolve("jackson-transformer").resolve(direction.defaultClassifier());
  }
}
