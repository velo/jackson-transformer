package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.BuildLog.Level;
import com.marvinformatics.jackson.transformer.DirectionDetector.DirectionDetectionException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/// The decisions every build tool shares; it returns them instead of calling the tool.
public final class BuildToolFacade {

  private final TransformSettings settings;
  private final BuildContext context;

  public BuildToolFacade(TransformSettings settings, BuildContext context) {
    this.settings = settings;
    this.context = context;
  }

  public Optional<TargetedTransformation> resolveTransformTarget() {
    return settings.skipAll() ? logSkipped("Skipping Jackson transformation") : resolveTarget();
  }

  public Optional<TargetedTransformation> resolveTestTarget(
      TestSettings testSettings, Path testClasses) {
    if (settings.skipAll() || testSettings.skipTests()) {
      return logSkipped("Skipping tests against transformed classes");
    }
    var target = resolveTarget();
    if (target.isPresent() && (testClasses == null || !Files.isDirectory(testClasses))) {
      return logSkipped("No test classes to run");
    }
    return target;
  }

  public TargetedTransformation bind(TargetJackson target) {
    return new TargetedTransformation(settings, context, target);
  }

  /// The configured target, else the other major of the detected Jackson.
  private Optional<TargetedTransformation> resolveTarget() {
    Direction direction;
    if (settings.targetJackson() != null) {
      direction = Direction.of(settings.targetJackson());
    } else {
      try {
        var dependencyDirection = DirectionDetector.findFromDependencies(context.dependencies());
        if (dependencyDirection.isPresent()) {
          direction = dependencyDirection.get();
        } else if (context.detectionClasses() != null) {
          direction = DirectionDetector.fromClasses(context.detectionClasses());
        } else if (settings.skipWithoutJackson()) {
          return logSkipped("No jackson-core or jackson-databind dependency; skipping");
        } else {
          direction = DirectionDetector.fromDependencies(context.dependencies());
        }
      } catch (DirectionDetectionException e) {
        throw new TransformationFailedException(e.getMessage(), e);
      }
      context.log().log(Level.INFO, "Detected target: " + direction.defaultClassifier());
    }
    return Optional.of(
        bind(TargetJackson.of(direction, settings.classifier(), settings.targetJacksonVersion())));
  }

  private <T> Optional<T> logSkipped(String reason) {
    context.log().log(Level.INFO, reason);
    return Optional.empty();
  }
}
