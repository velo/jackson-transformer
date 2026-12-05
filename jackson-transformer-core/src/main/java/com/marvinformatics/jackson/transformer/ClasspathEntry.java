package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import java.nio.file.Path;
import java.util.List;

public record ClasspathEntry(Path file, List<Coordinate> coordinates) {

  public ClasspathEntry {
    coordinates = List.copyOf(coordinates);
  }

  public static ClasspathEntry of(Coordinate coordinate, Path file) {
    return new ClasspathEntry(file, List.of(coordinate));
  }

  public static ClasspathEntry ofDetectedCoordinates(Path file) {
    return new ClasspathEntry(file, DirectionDetector.coordinatesOf(file));
  }

  String getGroupArtifactOrPath() {
    return coordinates.isEmpty()
        ? String.valueOf(file)
        : coordinates.get(0).groupId() + ":" + coordinates.get(0).artifactId();
  }
}
