package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.BuildLog.Level;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/// A transformation bound to the target the build decided on.
public final class TargetedTransformation {

  private final TransformSettings settings;
  private final BuildContext context;
  private final TargetJackson target;

  TargetedTransformation(TransformSettings settings, BuildContext context, TargetJackson target) {
    this.settings = settings;
    this.context = context;
    this.target = target;
  }

  public TargetJackson target() {
    return target;
  }

  public void transform(Path input, Path output, List<Path> linkClasspath) {
    var transformResult =
        JacksonTransformer.builder(target.direction())
            .classpath(linkClasspath)
            .excludes(settings.excludes())
            .jackson2Defaults(settings.jackson2Defaults())
            .build()
            .transform(input, output);
    var logRelativeDirectory = context.logRelativeDirectory();
    log(
        Level.INFO,
        logRelativeDirectory == null
            ? transformResult.summary()
            : transformResult.summary() + ": " + logRelativeDirectory.relativize(input));
    transformResult.notes().forEach(n -> log(Level.WARN, n));
    var linkReport = transformResult.report();
    var reportLineLevel = reportLineLevel(linkReport);
    linkReport.format().lines().forEach(l -> log(reportLineLevel, l));
    if (linkReport.hasErrors() && settings.failOnLinkError()) {
      throw new TransformationFailedException(
          "Link check failed with "
              + linkReport.errors().size()
              + " error(s); fix them, add excludes, or set "
              + context.disableLinkFailureHint());
    }
  }

  public TestPlan transformAndPlanTests(
      TestSettings testSettings,
      Path mainClasses,
      Path testClasses,
      Path workDirectory,
      List<Path> dependencies,
      List<Path> runnerClasspath) {
    var transformedMainClasses = workDirectory.resolve("classes");
    var transformedTestClasses = workDirectory.resolve("test-classes");
    if (Files.isDirectory(mainClasses)) {
      transform(mainClasses, transformedMainClasses, dependencies);
    }
    var linkClasspath = new ArrayList<Path>();
    linkClasspath.add(transformedMainClasses);
    linkClasspath.addAll(dependencies);
    transform(testClasses, transformedTestClasses, linkClasspath);
    var testJvmClasspath = new ArrayList<Path>();
    testJvmClasspath.add(transformedTestClasses);
    testJvmClasspath.addAll(linkClasspath);
    testJvmClasspath.addAll(runnerClasspath);
    var launcherArguments = new ArrayList<String>();
    launcherArguments.add(transformedTestClasses.toString());
    launcherArguments.addAll(testSettings.testIncludes());
    testSettings.testExcludes().forEach(e -> launcherArguments.add("!" + e));
    log(Level.INFO, "Running tests against " + target.direction().defaultClassifier() + " classes");
    return new TestPlan(testJvmClasspath, testSettings.argLine(), launcherArguments);
  }

  private static Level reportLineLevel(LinkReport linkReport) {
    if (linkReport.hasErrors()) {
      return Level.ERROR;
    }
    return linkReport.warnings().isEmpty() ? Level.CLEAN_LINK_REPORT : Level.LINK_REPORT_WARNINGS;
  }

  private void log(Level level, String message) {
    context.log().log(level, message);
  }
}
