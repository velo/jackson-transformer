package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import java.nio.file.Path;
import java.util.List;

/// What the build tool resolved before the core runs, as plain data.
public record BuildContext(
    List<Coordinate> dependencies,
    Path detectionClasses,
    Path logRelativeDirectory,
    String disableLinkFailureHint,
    BuildLog log) {

  public BuildContext {
    dependencies = List.copyOf(dependencies);
  }

  public static BuildContext of(String disableLinkFailureHint, BuildLog log) {
    return new BuildContext(List.of(), null, null, disableLinkFailureHint, log);
  }

  public BuildContext withDependencies(List<Coordinate> dependencies) {
    return new BuildContext(
        dependencies, detectionClasses, logRelativeDirectory, disableLinkFailureHint, log);
  }

  public BuildContext withDetectionClasses(Path detectionClasses) {
    return new BuildContext(
        dependencies, detectionClasses, logRelativeDirectory, disableLinkFailureHint, log);
  }

  public BuildContext withLogRelativeDirectory(Path logRelativeDirectory) {
    return new BuildContext(
        dependencies, detectionClasses, logRelativeDirectory, disableLinkFailureHint, log);
  }
}
