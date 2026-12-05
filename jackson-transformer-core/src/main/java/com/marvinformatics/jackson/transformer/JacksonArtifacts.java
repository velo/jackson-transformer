package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/// Maps a Jackson artifact of the source major to its counterpart in the target major.
public final class JacksonArtifacts {

  /// What to do with one dependency when moving a classpath to the target Jackson.
  public sealed interface Swap {
    record Keep() implements Swap {}

    record Drop() implements Swap {}

    record Replace(String groupId, String artifactId) implements Swap {}
  }

  private static final String ANNOTATIONS = "jackson-annotations";
  private static final Set<String> BUILT_INTO_DATABIND_3 =
      Set.of("jackson-datatype-jsr310", "jackson-datatype-jdk8", "jackson-module-parameter-names");
  private static final Map<String, String> TO_3 =
      Map.of(
          "com.fasterxml.jackson.core", "tools.jackson.core",
          "com.fasterxml.jackson.dataformat", "tools.jackson.dataformat",
          "com.fasterxml.jackson.datatype", "tools.jackson.datatype",
          "com.fasterxml.jackson.module", "tools.jackson.module",
          "com.fasterxml.jackson.jakarta.rs", "tools.jackson.jakarta.rs",
          "com.fasterxml.jackson.jr", "tools.jackson.jr");

  private JacksonArtifacts() {}

  public static Swap swap(Direction direction, String groupId, String artifactId) {
    if (ANNOTATIONS.equals(artifactId)) {
      return new Swap.Keep();
    }
    if (direction == Direction.TO_JACKSON_3) {
      var target = TO_3.get(groupId);
      if (target == null) {
        return new Swap.Keep();
      }
      return BUILT_INTO_DATABIND_3.contains(artifactId)
          ? new Swap.Drop()
          : new Swap.Replace(target, artifactId);
    }
    return TO_3.entrySet().stream()
        .filter(e -> e.getValue().equals(groupId))
        .findFirst()
        .<Swap>map(e -> new Swap.Replace(e.getKey(), artifactId))
        .orElse(new Swap.Keep());
  }

  /// `databind` plus the target-major `groupId:artifactId` of every coordinate [#swap] replaces.
  public static Set<String> counterparts(Direction direction, Collection<Coordinate> coordinates) {
    var counterparts = new LinkedHashSet<String>();
    counterparts.add(databind(direction));
    for (var coordinate : coordinates) {
      if (swap(direction, coordinate.groupId(), coordinate.artifactId())
          instanceof Swap.Replace replace) {
        counterparts.add(replace.groupId() + ":" + replace.artifactId());
      }
    }
    return counterparts;
  }

  public static Optional<String> findTargetModule(
      Direction direction, String groupId, String artifactId) {
    var swap = swap(direction, groupId, artifactId);
    if (swap instanceof Swap.Replace replace) {
      return Optional.of(replace.groupId() + ":" + replace.artifactId());
    }
    return swap instanceof Swap.Drop ? Optional.of(databind(direction)) : Optional.empty();
  }

  /// The target `jackson-databind`, which the link check always needs.
  public static String databind(Direction direction) {
    return (direction == Direction.TO_JACKSON_3
            ? "tools.jackson.core"
            : "com.fasterxml.jackson.core")
        + ":jackson-databind";
  }
}
