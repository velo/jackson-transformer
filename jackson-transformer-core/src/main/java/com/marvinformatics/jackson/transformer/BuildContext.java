package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import java.nio.file.Path;
import java.util.List;

/// What the build tool resolved before the core runs, as plain data.
public record BuildContext(
    List<Coordinate> dependencies,
    Path detectionClasses,
    Path testClasses,
    Path baseDirectory,
    String failOnLinkErrorOff,
    BuildLog log) {

  public BuildContext {
    dependencies = List.copyOf(dependencies);
  }

  public static BuildContext of(String failOnLinkErrorOff, BuildLog log) {
    return new BuildContext(List.of(), null, null, null, failOnLinkErrorOff, log);
  }

  public BuildContext withDependencies(List<Coordinate> dependencies) {
    return new BuildContext(
        dependencies, detectionClasses, testClasses, baseDirectory, failOnLinkErrorOff, log);
  }

  public BuildContext withDetectionClasses(Path classes) {
    return new BuildContext(
        dependencies, classes, testClasses, baseDirectory, failOnLinkErrorOff, log);
  }

  public BuildContext withTestClasses(Path classes) {
    return new BuildContext(
        dependencies, detectionClasses, classes, baseDirectory, failOnLinkErrorOff, log);
  }

  public BuildContext withBaseDirectory(Path directory) {
    return new BuildContext(
        dependencies, detectionClasses, testClasses, directory, failOnLinkErrorOff, log);
  }
}
