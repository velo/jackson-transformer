package com.marvinformatics.jackson.transformer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/// Picks the [Direction] from what a project or a jar already uses: Jackson 2 code is moved to
/// Jackson 3 and Jackson 3 code to Jackson 2.
public final class DirectionDetector {

  private static final Set<String> GROUPS =
      Set.of("com.fasterxml.jackson.core", "tools.jackson.core");
  private static final Set<String> ARTIFACTS = Set.of("jackson-core", "jackson-databind");
  private static final Pattern JAR_NAME =
      Pattern.compile("(jackson-(?:core|databind))-(\\d+)\\..*\\.jar");

  private DirectionDetector() {}

  /// A resolved dependency.
  public record Coordinate(String groupId, String artifactId, String version) {

    boolean isJacksonCore() {
      return GROUPS.contains(groupId) && ARTIFACTS.contains(artifactId);
    }

    String major() {
      var dot = version.indexOf('.');
      return dot < 0 ? version : version.substring(0, dot);
    }
  }

  /// The direction for these resolved dependencies, empty when none is `jackson-core` or
  /// `jackson-databind`.
  ///
  /// The major of their version decides, not the group: `jackson-annotations` stays 2.x in both
  /// worlds and is ignored.
  public static Optional<Direction> findFromDependencies(Collection<Coordinate> dependencies) {
    var jackson2 = new TreeSet<String>();
    var jackson3 = new TreeSet<String>();
    for (var dependency : dependencies) {
      if (!dependency.isJacksonCore()) {
        continue;
      }
      var coordinate =
          dependency.groupId() + ":" + dependency.artifactId() + ":" + dependency.version();
      switch (dependency.major()) {
        case "2" -> jackson2.add(coordinate);
        case "3" -> jackson3.add(coordinate);
        default -> {}
      }
    }
    return decide(jackson2, jackson3, "dependencies");
  }

  /// Like [#findFromDependencies], but neither major is an error too.
  public static Direction fromDependencies(Collection<Coordinate> dependencies) {
    return findFromDependencies(dependencies).orElseThrow(() -> neither("dependencies"));
  }

  /// The Jackson core and databind jars among these files.
  public static List<Coordinate> dependenciesOf(Collection<Path> files) {
    return files.stream()
        .flatMap(file -> coordinatesOf(file).stream())
        .filter(Coordinate::isJacksonCore)
        .toList();
  }

  /// What a jar was published as, read from its `META-INF/maven/**/pom.properties` or, for Jackson
  /// core and databind, its file name; empty for anything else.
  public static List<Coordinate> coordinatesOf(Path file) {
    if (!Files.isRegularFile(file) || !file.toString().endsWith(".jar")) {
      return List.of();
    }
    var found = pomProperties(file);
    if (found.isEmpty()) {
      var name = JAR_NAME.matcher(file.getFileName().toString());
      if (name.matches()) {
        var group = "2".equals(name.group(2)) ? "com.fasterxml.jackson.core" : "tools.jackson.core";
        found = List.of(new Coordinate(group, name.group(1), name.group(2) + ".x"));
      }
    }
    return found;
  }

  /// Detects from the classes of a jar or class directory.
  public static Direction fromClasses(Path input) {
    var source = "classes of " + input.getFileName();
    return decide(
            references(input, "com/fasterxml/jackson/"),
            references(input, "tools/jackson/"),
            source)
        .orElseThrow(() -> neither(source));
  }

  private static TreeSet<String> references(Path input, String prefix) {
    var found = new TreeSet<String>();
    var remapper =
        new Remapper(Opcodes.ASM9) {
          @Override
          public String map(String internalName) {
            if (internalName.startsWith(prefix)
                && !internalName.startsWith("com/fasterxml/jackson/annotation/")) {
              found.add(internalName.replace('/', '.'));
            }
            return internalName;
          }
        };
    try {
      if (Files.isDirectory(input)) {
        try (var files = Files.walk(input)) {
          for (var file : files.filter(f -> f.toString().endsWith(".class")).toList()) {
            scan(Files.readAllBytes(file), remapper);
          }
        }
      } else {
        try (var zip = new ZipFile(input.toFile())) {
          var entries = zip.entries();
          while (entries.hasMoreElements()) {
            var entry = entries.nextElement();
            if (entry.getName().endsWith(".class")) {
              try (var in = zip.getInputStream(entry)) {
                scan(in.readAllBytes(), remapper);
              }
            }
          }
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + input, e);
    }
    return found;
  }

  private static List<Coordinate> pomProperties(Path jar) {
    var found = new ArrayList<Coordinate>();
    try (var zip = new ZipFile(jar.toFile())) {
      var entries = zip.entries();
      while (entries.hasMoreElements()) {
        var entry = entries.nextElement();
        if (entry.getName().startsWith("META-INF/maven/")
            && entry.getName().endsWith("/pom.properties")) {
          var properties = new Properties();
          try (var in = zip.getInputStream(entry)) {
            properties.load(in);
          }
          var dependency =
              new Coordinate(
                  properties.getProperty("groupId", ""),
                  properties.getProperty("artifactId", ""),
                  properties.getProperty("version", ""));
          found.add(dependency);
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + jar, e);
    }
    return found;
  }

  private static void scan(byte[] bytes, Remapper remapper) {
    new ClassReader(bytes)
        .accept(new ClassRemapper(new ClassVisitor(Opcodes.ASM9) {}, remapper), 0);
  }

  private static Optional<Direction> decide(
      TreeSet<String> jackson2, TreeSet<String> jackson3, String source) {
    if (!jackson2.isEmpty() && !jackson3.isEmpty()) {
      throw failure(
          source,
          "both Jackson 2 (" + jackson2.first() + ") and Jackson 3 (" + jackson3.first() + ")");
    }
    if (!jackson2.isEmpty()) {
      return Optional.of(Direction.TO_JACKSON_3);
    }
    return jackson3.isEmpty() ? Optional.empty() : Optional.of(Direction.TO_JACKSON_2);
  }

  private static DirectionDetectionException neither(String source) {
    return failure(source, "neither Jackson 2 nor Jackson 3");
  }

  private static DirectionDetectionException failure(String source, String found) {
    return new DirectionDetectionException(
        "Cannot detect the Jackson direction: the "
            + source
            + " reference "
            + found
            + ". Set the target explicitly: Maven <to>3</to> or <to>2</to>,"
            + " Gradle jacksonTransformer.to = \"3\", Ant to=\"3\", CLI --to 3.");
  }

  /// Thrown when the input references both Jackson majors or neither.
  public static final class DirectionDetectionException extends IllegalStateException {
    DirectionDetectionException(String message) {
      super(message);
    }
  }
}
