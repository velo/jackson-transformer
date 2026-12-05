package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.BuildLog.Level;
import com.marvinformatics.jackson.transformer.DirectionDetector.DirectionDetectionException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/// The orchestration every build tool shares; it returns decisions instead of calling the tool.
public final class JacksonTransformation {

  public enum Goal {
    TRANSFORM,
    TEST
  }

  private final TransformSettings settings;
  private final BuildContext context;

  public JacksonTransformation(TransformSettings settings, BuildContext context) {
    this.settings = settings;
    this.context = context;
  }

  /// The configured target, else the other major of the detected Jackson.
  public Outcome<Target> target(Goal goal) {
    if (settings.skip() || (goal == Goal.TEST && settings.skipTests())) {
      return skip(
          goal == Goal.TEST
              ? "Skipping tests against transformed classes"
              : "Skipping Jackson transformation");
    }
    Direction direction;
    if (settings.to() != null) {
      direction = Direction.of(settings.to());
    } else {
      try {
        var found = DirectionDetector.findFromDependencies(context.dependencies());
        if (found.isPresent()) {
          direction = found.get();
        } else if (context.detectionClasses() != null) {
          direction = DirectionDetector.fromClasses(context.detectionClasses());
        } else if (settings.skipWithoutJackson()) {
          return skip("No jackson-core or jackson-databind dependency; skipping");
        } else {
          direction = DirectionDetector.fromDependencies(context.dependencies());
        }
      } catch (DirectionDetectionException e) {
        return new Outcome.Failed<>(e.getMessage());
      }
      log(Level.INFO, "Detected target: " + direction.defaultClassifier());
    }
    if (goal == Goal.TEST
        && (context.testClasses() == null || !Files.isDirectory(context.testClasses()))) {
      return skip("No test classes to run");
    }
    var classifier =
        settings.classifier() == null ? direction.defaultClassifier() : settings.classifier();
    var version =
        settings.jacksonVersion() == null
            ? TransformSettings.defaultJacksonVersion(direction)
            : settings.jacksonVersion();
    return new Outcome.Done<>(new Target(direction, classifier, version));
  }

  public Outcome<Path> transform(
      Direction direction, Path input, Path output, List<Path> classpath) {
    var result =
        JacksonTransformer.builder(direction)
            .classpath(classpath)
            .excludes(settings.excludes())
            .jackson2Defaults(settings.jackson2Defaults())
            .build()
            .transform(input, output);
    var base = context.baseDirectory();
    log(
        Level.INFO,
        base == null ? result.summary() : result.summary() + ": " + base.relativize(input));
    result.notes().forEach(n -> log(Level.WARN, n));
    var report = result.report();
    var level =
        report.hasErrors()
            ? Level.ERROR
            : report.warnings().isEmpty() ? Level.DETAIL : Level.NOTICE;
    report.format().lines().forEach(l -> log(level, l));
    if (report.hasErrors() && settings.failOnLinkError()) {
      return new Outcome.Failed<>(
          "Link check failed with "
              + report.errors().size()
              + " error(s); fix them, add excludes, or set "
              + context.failOnLinkErrorOff());
    }
    return new Outcome.Done<>(output);
  }

  /// Transforms main and test classes into `work` and plans the JVM that runs the tests.
  public Outcome<TestPlan> test(
      Target target, Path classes, Path work, List<Path> dependencies, List<Path> runner) {
    var direction = target.direction();
    var transformedClasses = work.resolve("classes");
    var transformedTestClasses = work.resolve("test-classes");
    if (Files.isDirectory(classes)) {
      var main = transform(direction, classes, transformedClasses, dependencies);
      if (main instanceof Outcome.Failed<Path> failed) {
        return new Outcome.Failed<>(failed.message());
      }
    }
    var linkClasspath = new ArrayList<Path>();
    linkClasspath.add(transformedClasses);
    linkClasspath.addAll(dependencies);
    var tests = transform(direction, context.testClasses(), transformedTestClasses, linkClasspath);
    if (tests instanceof Outcome.Failed<Path> failed) {
      return new Outcome.Failed<>(failed.message());
    }
    var classpath = new ArrayList<Path>();
    classpath.add(transformedTestClasses);
    classpath.addAll(linkClasspath);
    classpath.addAll(runner);
    var arguments = new ArrayList<String>();
    arguments.add(transformedTestClasses.toString());
    arguments.addAll(settings.includes());
    settings.testExcludes().forEach(e -> arguments.add("!" + e));
    log(Level.INFO, "Running tests against " + direction.defaultClassifier() + " classes");
    return new Outcome.Done<>(new TestPlan(classpath, settings.argLine(), arguments));
  }

  private <T> Outcome<T> skip(String reason) {
    log(Level.INFO, reason);
    return new Outcome.Skipped<>(reason);
  }

  private void log(Level level, String message) {
    context.log().log(level, message);
  }
}
