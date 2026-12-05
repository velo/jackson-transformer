package com.marvinformatics.jackson.transformer.ant;

import com.marvinformatics.jackson.transformer.Direction;
import com.marvinformatics.jackson.transformer.DirectionDetector;
import com.marvinformatics.jackson.transformer.DirectionDetector.DirectionDetectionException;
import com.marvinformatics.jackson.transformer.JacksonArtifacts;
import com.marvinformatics.jackson.transformer.JacksonArtifacts.Swap;
import com.marvinformatics.jackson.transformer.JacksonTransformer;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.Task;
import org.apache.tools.ant.types.Path;
import org.apache.tools.ant.types.Reference;

abstract class AbstractJacksonTask extends Task {

  private String to;
  private Path classpath;
  private Path targetClasspath;
  private String excludes = "";
  private boolean jackson2Defaults;
  private boolean failOnLinkError = true;
  private Direction direction;

  /// Target Jackson major, `3` or `2`; detected when unset.
  public void setTo(String to) {
    this.to = to;
  }

  /// The project's own classpath: it decides the direction, and its non-Jackson jars back the link
  /// check and the tests.
  public Path createClasspath() {
    if (classpath == null) {
      classpath = new Path(getProject());
    }
    return classpath.createPath();
  }

  public void setClasspathRef(Reference reference) {
    createClasspath().setRefid(reference);
  }

  /// The other major's Jackson jars, which replace the project's own.
  public Path createTargetClasspath() {
    if (targetClasspath == null) {
      targetClasspath = new Path(getProject());
    }
    return targetClasspath.createPath();
  }

  public void setTargetClasspathRef(Reference reference) {
    createTargetClasspath().setRefid(reference);
  }

  /// Comma-separated class name globs whose link errors only warn.
  public void setExcludes(String excludes) {
    this.excludes = excludes;
  }

  public void setJackson2Defaults(boolean jackson2Defaults) {
    this.jackson2Defaults = jackson2Defaults;
  }

  public void setFailOnLinkError(boolean failOnLinkError) {
    this.failOnLinkError = failOnLinkError;
  }

  /// The configured target, else the other major of the classpath's Jackson, else of the classes'.
  Direction direction(File classes) {
    if (direction == null) {
      try {
        direction =
            to != null && !to.isBlank()
                ? Direction.of(to)
                : DirectionDetector.findFromDependencies(
                        DirectionDetector.dependenciesOf(
                            files(classpath).stream().map(File::toPath).toList()))
                    .orElseGet(() -> DirectionDetector.fromClasses(classes.toPath()));
      } catch (DirectionDetectionException e) {
        throw new BuildException(e.getMessage(), e, getLocation());
      }
      log("Detected target: " + direction.defaultClassifier());
    }
    return direction;
  }

  /// The target classpath followed by the whole classpath: both majors stay, since other
  /// libraries on a test classpath may still need the source one.
  List<File> addedClasspath(Direction direction) {
    requireTargetClasspath(direction);
    var result = new ArrayList<>(files(targetClasspath));
    result.addAll(files(classpath));
    return result;
  }

  private void requireTargetClasspath(Direction direction) {
    if (targetClasspath == null) {
      throw new BuildException(
          "Set targetclasspath to the "
              + direction.defaultClassifier()
              + " jars (jackson-databind and the modules you use), e.g. from ivy:cachepath",
          getLocation());
    }
  }

  /// The classpath with its Jackson jars replaced by the target classpath.
  List<File> swappedClasspath(Direction direction) {
    requireTargetClasspath(direction);
    var result = new ArrayList<File>();
    for (var file : files(classpath)) {
      var swapped =
          DirectionDetector.coordinatesOf(file.toPath()).stream()
              .map(c -> JacksonArtifacts.swap(direction, c.groupId(), c.artifactId()))
              .anyMatch(swap -> !(swap instanceof Swap.Keep));
      if (!swapped) {
        result.add(file);
      }
    }
    result.addAll(files(targetClasspath));
    return result;
  }

  void transform(File input, File output, List<File> linkClasspath) {
    var result =
        JacksonTransformer.builder(direction(input))
            .classpath(linkClasspath.stream().map(File::toPath).toList())
            .excludes(
                Arrays.stream(excludes.split(","))
                    .map(String::trim)
                    .filter(e -> !e.isEmpty())
                    .toList())
            .jackson2Defaults(jackson2Defaults)
            .build()
            .transform(input.toPath(), output.toPath());
    log(result.summary() + ": " + input);
    result.notes().forEach(n -> log(n, Project.MSG_WARN));
    var report = result.report();
    var level = report.hasErrors() ? Project.MSG_ERR : Project.MSG_INFO;
    report.format().lines().forEach(l -> log(l, level));
    if (report.hasErrors() && failOnLinkError) {
      throw new BuildException(
          "Link check failed with "
              + report.errors().size()
              + " error(s); fix them, add excludes, or set failonlinkerror=\"false\"",
          getLocation());
    }
  }

  static List<File> files(Path path) {
    return path == null ? List.of() : Arrays.stream(path.list()).map(File::new).toList();
  }
}
