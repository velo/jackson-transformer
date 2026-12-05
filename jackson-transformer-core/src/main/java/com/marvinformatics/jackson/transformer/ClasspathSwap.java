package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.JacksonArtifacts.Swap;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;

public record ClasspathSwap(Direction direction, List<ClasspathEntry> projectEntries) {

  public ClasspathSwap {
    projectEntries = List.copyOf(projectEntries);
  }

  public List<String> targetModules() {
    var coordinates = projectEntries.stream().flatMap(e -> e.coordinates().stream()).toList();
    return List.copyOf(JacksonArtifacts.counterparts(direction, coordinates));
  }

  public List<Path> swapJacksonOnClasspath(Collection<ClasspathEntry> targetJacksonEntries) {
    var keptEntries =
        projectEntries.stream()
            .filter(
                entry ->
                    entry.coordinates().stream()
                        .allMatch(
                            c ->
                                JacksonArtifacts.swap(direction, c.groupId(), c.artifactId())
                                    instanceof Swap.Keep))
            .toList();
    return mergeTargetsAheadOfKept(targetJacksonEntries, keptEntries);
  }

  /// Keeps every project entry, so test libraries stay on the source major.
  public List<Path> prependTargetJacksonToClasspath(
      Collection<ClasspathEntry> targetJacksonEntries) {
    return mergeTargetsAheadOfKept(targetJacksonEntries, projectEntries);
  }

  private static List<Path> mergeTargetsAheadOfKept(
      Collection<ClasspathEntry> targetJacksonEntries, List<ClasspathEntry> keptEntries) {
    var pathByArtifact = new LinkedHashMap<String, Path>();
    targetJacksonEntries.forEach(
        t -> pathByArtifact.putIfAbsent(t.getGroupArtifactOrPath(), t.file()));
    keptEntries.stream()
        .filter(k -> k.file() != null)
        .forEach(k -> pathByArtifact.putIfAbsent(k.getGroupArtifactOrPath(), k.file()));
    return List.copyOf(pathByArtifact.values());
  }
}
