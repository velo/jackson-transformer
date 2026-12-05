package com.marvinformatics.jackson.transformer.ant;

import com.marvinformatics.jackson.transformer.BuildContext;
import com.marvinformatics.jackson.transformer.BuildLog.Level;
import com.marvinformatics.jackson.transformer.ClasspathEntry;
import com.marvinformatics.jackson.transformer.JacksonTransformation;
import com.marvinformatics.jackson.transformer.JacksonTransformation.Goal;
import com.marvinformatics.jackson.transformer.Target;
import com.marvinformatics.jackson.transformer.TransformSettings;
import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.Task;
import org.apache.tools.ant.types.Path;
import org.apache.tools.ant.types.Reference;

abstract class AbstractJacksonTask extends Task {

  final TransformSettings.Builder settings = TransformSettings.builder();
  private Path classpath;
  private Path targetClasspath;
  JacksonTransformation transformation;

  /// Target Jackson major, `3` or `2`; detected when unset.
  public void setTo(String to) {
    settings.to(to);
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
    settings.excludes(TransformSettings.split(excludes));
  }

  public void setJackson2Defaults(boolean jackson2Defaults) {
    settings.jackson2Defaults(jackson2Defaults);
  }

  public void setFailOnLinkError(boolean failOnLinkError) {
    settings.failOnLinkError(failOnLinkError);
  }

  Optional<Target> target(Goal goal, File classes, File testClasses) {
    var context =
        BuildContext.of("failonlinkerror=\"false\"", this::log)
            .withDependencies(
                entries(classpath).stream().flatMap(e -> e.coordinates().stream()).toList())
            .withDetectionClasses(classes.toPath())
            .withTestClasses(testClasses == null ? null : testClasses.toPath())
            .withBaseDirectory(getProject().getBaseDir().toPath());
    transformation = new JacksonTransformation(settings.build(), context);
    return transformation.target(goal).orThrow(this::failure);
  }

  List<ClasspathEntry> projectEntries() {
    return entries(classpath);
  }

  List<ClasspathEntry> targets(Target target) {
    if (targetClasspath == null) {
      throw failure(
          "Set targetclasspath to the "
              + target.direction().defaultClassifier()
              + " jars (jackson-databind and the modules you use), e.g. from ivy:cachepath");
    }
    return entries(targetClasspath);
  }

  BuildException failure(String message) {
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

  private static List<ClasspathEntry> entries(Path path) {
    return path == null
        ? List.of()
        : Arrays.stream(path.list()).map(f -> ClasspathEntry.read(new File(f).toPath())).toList();
  }
}
