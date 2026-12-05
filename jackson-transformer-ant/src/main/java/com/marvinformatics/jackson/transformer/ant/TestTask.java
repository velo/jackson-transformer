package com.marvinformatics.jackson.transformer.ant;

import com.marvinformatics.jackson.transformer.ClasspathSwap;
import com.marvinformatics.jackson.transformer.JacksonTransformation.Goal;
import com.marvinformatics.jackson.transformer.TestPlan;
import com.marvinformatics.jackson.transformer.TransformSettings;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;
import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.taskdefs.Java;

/// `<jt:test classes=".." testclasses=".." classpathref=".." targetclasspathref=".."/>` transforms
/// the classes and test classes and runs the tests on the JUnit Platform in a forked JVM, with the
/// other Jackson major on the classpath; the classpath must carry `junit-platform-launcher`.
public class TestTask extends AbstractJacksonTask {

  private static final String LAUNCHER = "org/junit/platform/launcher/core/LauncherFactory.class";

  private File classes;
  private File testClasses;
  private File workDir;

  public void setClasses(File classes) {
    this.classes = classes;
  }

  public void setTestClasses(File testClasses) {
    this.testClasses = testClasses;
  }

  /// Where the transformed classes go; defaults to `build/jackson-transformer/<classifier>`.
  public void setWorkDir(File workDir) {
    this.workDir = workDir;
  }

  /// Comma-separated class name regular expressions of the tests to run.
  public void setIncludes(String includes) {
    settings.includes(TransformSettings.split(includes));
  }

  /// Comma-separated class name regular expressions of tests not to run.
  public void setTestExcludes(String testExcludes) {
    settings.testExcludes(TransformSettings.split(testExcludes));
  }

  public void setArgLine(String argLine) {
    settings.argLine(argLine);
  }

  @Override
  public void execute() {
    if (classes == null || testClasses == null) {
      throw new BuildException("classes and testclasses are required", getLocation());
    }
    var found = target(Goal.TEST, classes, testClasses);
    if (found.isEmpty()) {
      return;
    }
    var target = found.get();
    var work =
        workDir != null
            ? workDir.toPath()
            : target.workDirectory(getProject().getBaseDir().toPath().resolve("build"));
    var dependencies =
        ClasspathSwap.combineTargetAndSourceClasspaths(target, projectEntries(), targets(target));
    if (dependencies.stream().noneMatch(TestTask::hasLauncher)) {
      throw new BuildException(
          "Put junit-platform-launcher, in your JUnit version, on the classpath", getLocation());
    }
    var plan =
        transformation
            .test(target, classes.toPath(), work, dependencies, List.of(runnerJar()))
            .orThrow(this::failure)
            .orElseThrow();
    var java = new Java(this);
    java.setFork(true);
    java.setFailonerror(true);
    java.setClassname(TestPlan.MAIN_CLASS);
    var classpath = java.createClasspath();
    plan.classpath().forEach(p -> classpath.setLocation(p.toFile()));
    if (!plan.argLine().isEmpty()) {
      java.createJvmarg().setLine(plan.argLine());
    }
    plan.arguments().forEach(a -> java.createArg().setValue(a));
    java.execute();
  }

  private static boolean hasLauncher(Path path) {
    var file = path.toFile();
    if (file.isDirectory()) {
      return new File(file, LAUNCHER).isFile();
    }
    if (!file.getName().endsWith(".jar")) {
      return false;
    }
    try (var zip = new ZipFile(file)) {
      return zip.getEntry(LAUNCHER) != null;
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file, e);
    }
  }

  private static Path runnerJar() {
    var resource =
        TestTask.class
            .getClassLoader()
            .getResource(TestPlan.MAIN_CLASS.replace('.', '/') + ".class");
    if (resource == null) {
      throw new BuildException("jackson-transformer-junit-runner is missing from the taskdef");
    }
    try {
      if ("jar".equals(resource.getProtocol())) {
        var connection = (JarURLConnection) resource.openConnection();
        return Path.of(connection.getJarFileURL().toURI());
      }
      var file = new File(resource.toURI());
      var depth = TestPlan.MAIN_CLASS.split("\\.").length;
      for (var i = 0; i < depth; i++) {
        file = file.getParentFile();
      }
      return file.toPath();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (URISyntaxException e) {
      throw new BuildException(e);
    }
  }
}
