package com.marvinformatics.jackson.transformer.ant;

import com.marvinformatics.jackson.transformer.BuildContext;
import com.marvinformatics.jackson.transformer.BuildLog.Level;
import com.marvinformatics.jackson.transformer.BuildToolFacade;
import com.marvinformatics.jackson.transformer.ClasspathEntry;
import com.marvinformatics.jackson.transformer.TargetJackson;
import com.marvinformatics.jackson.transformer.TransformSettings;
import com.marvinformatics.jackson.transformer.TransformationFailedException;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.Task;
import org.apache.tools.ant.types.Path;
import org.apache.tools.ant.types.Reference;

abstract class AbstractJacksonTask extends Task {

  final TransformSettings.Builder settingsBuilder = TransformSettings.builder();
  private Path classpath;
  private Path targetClasspath;

  /// Target Jackson major, `3` or `2`; detected when unset.
  public void setTo(String to) {
    settingsBuilder.targetJackson(to);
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
    settingsBuilder.excludes(TransformSettings.splitCommaSeparatedNonBlank(excludes));
  }

  public void setJackson2Defaults(boolean jackson2Defaults) {
    settingsBuilder.jackson2Defaults(jackson2Defaults);
  }

  public void setFailOnLinkError(boolean failOnLinkError) {
    settingsBuilder.failOnLinkError(failOnLinkError);
  }

  @Override
  public final void execute() {
    try {
      executeTask();
    } catch (TransformationFailedException e) {
      throw new BuildException(e.getMessage(), e, getLocation());
    }
  }

  abstract void executeTask();

  BuildToolFacade createBuildToolFacade(File detectionClasses) {
    var buildContext =
        BuildContext.of("failonlinkerror=\"false\"", this::log)
            .withDependencies(
                readProjectClasspath().stream().flatMap(e -> e.coordinates().stream()).toList())
            .withDetectionClasses(detectionClasses.toPath())
            .withLogRelativeDirectory(getProject().getBaseDir().toPath());
    return new BuildToolFacade(settingsBuilder.build(), buildContext);
  }

  List<ClasspathEntry> readProjectClasspath() {
    return readClasspathEntries(classpath);
  }

  List<ClasspathEntry> requireTargetClasspathEntries(TargetJackson target) {
    if (targetClasspath == null) {
      throw createBuildException(
          "Set targetclasspath to the "
              + target.direction().defaultClassifier()
              + " jars (jackson-databind and the modules you use), e.g. from ivy:cachepath");
    }
    return readClasspathEntries(targetClasspath);
  }

  BuildException createBuildException(String message) {
    return new BuildException(message, getLocation());
  }

  private void log(Level level, String message) {
    log(
        message,
        switch (level) {
          case WARN -> Project.MSG_WARN;
          case ERROR -> Project.MSG_ERR;
          default -> Project.MSG_INFO;
        });
  }

  private static List<ClasspathEntry> readClasspathEntries(Path antClasspath) {
    return antClasspath == null
        ? List.of()
        : Arrays.stream(antClasspath.list())
            .map(f -> ClasspathEntry.ofDetectedCoordinates(new File(f).toPath()))
            .toList();
  }
}
