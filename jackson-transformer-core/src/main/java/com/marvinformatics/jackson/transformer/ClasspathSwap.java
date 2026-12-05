package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.JacksonArtifacts.Swap;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

/// The target modules a classpath swap resolves, and the entries it keeps.
public record ClasspathSwap(List<String> targetModules, List<ClasspathEntry> kept) {

  public ClasspathSwap {
    targetModules = List.copyOf(targetModules);
    kept = List.copyOf(kept);
  }

  public static ClasspathSwap of(
      Direction direction, Collection<ClasspathEntry> entries, boolean keepSource) {
    var kept = new ArrayList<ClasspathEntry>();
    for (var entry : entries) {
      var keep =
          entry.coordinates().stream()
              .allMatch(
                  c ->
                      JacksonArtifacts.swap(direction, c.groupId(), c.artifactId())
                          instanceof Swap.Keep);
      if ((keepSource || keep) && entry.file() != null) {
        kept.add(entry);
      }
    }
    var coordinates = entries.stream().flatMap(e -> e.coordinates().stream()).toList();
    return new ClasspathSwap(
        List.copyOf(JacksonArtifacts.counterparts(direction, coordinates)), kept);
  }

  /// The target entries, then the entries that are not source-major Jackson.
  public static List<Path> swappedClasspath(
      Target target, Collection<ClasspathEntry> entries, Collection<ClasspathEntry> targets) {
    return of(target.direction(), entries, false).classpath(targets);
  }

  /// The target entries ahead of every entry, so test libraries keep the source major.
  public static List<Path> combineTargetAndSourceClasspaths(
      Target target, Collection<ClasspathEntry> entries, Collection<ClasspathEntry> targets) {
    return of(target.direction(), entries, true).classpath(targets);
  }

  public static Optional<String> substitute(
      Direction direction, String groupId, String artifactId) {
    var swap = JacksonArtifacts.swap(direction, groupId, artifactId);
    if (swap instanceof Swap.Replace replace) {
      return Optional.of(replace.groupId() + ":" + replace.artifactId());
    }
    return swap instanceof Swap.Drop
        ? Optional.of(JacksonArtifacts.databind(direction))
        : Optional.empty();
  }

  /// The resolved targets first, so their versions win, then the kept entries not among them.
  public List<Path> classpath(Collection<ClasspathEntry> targets) {
    var byKey = new LinkedHashMap<String, Path>();
    targets.forEach(t -> byKey.putIfAbsent(t.key(), t.file()));
    kept.forEach(k -> byKey.putIfAbsent(k.key(), k.file()));
    return List.copyOf(byKey.values());
  }
}
