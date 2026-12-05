package com.marvinformatics.jackson.transformer.ant;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.JarURLConnection;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipFile;
import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.taskdefs.Java;

/// `<jt:test classes=".." testclasses=".." classpathref=".." targetclasspathref=".."/>` transforms
/// the classes and test classes and runs the tests on the JUnit Platform in a forked JVM, with the
/// other Jackson major on the classpath; the classpath must carry `junit-platform-launcher`.
public class TestTask extends AbstractJacksonTask {

  private static final String RUNNER =
      "com.marvinformatics.jackson.transformer.junit.TransformedTestRunner";
  private static final String LAUNCHER = "org/junit/platform/launcher/core/LauncherFactory.class";

  private File classes;
  private File testClasses;
  private File workDir;
  private String includes = "";
  private String testExcludes = "";
  private String argLine = "";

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
    this.includes = includes;
  }

  /// Comma-separated class name regular expressions of tests not to run.
  public void setTestExcludes(String testExcludes) {
    this.testExcludes = testExcludes;
  }

  public void setArgLine(String argLine) {
    this.argLine = argLine;
  }

  @Override
  public void execute() {
    if (classes == null || testClasses == null) {
      throw new BuildException("classes and testclasses are required", getLocation());
    }
    var direction = direction(classes);
    var work =
        workDir != null
            ? workDir
            : new File(
                getProject().getBaseDir(),
                "build/jackson-transformer/" + direction.defaultClassifier());
    var transformedClasses = new File(work, "classes");
    var transformedTestClasses = new File(work, "test-classes");
    var dependencies = combineTargetAndSourceClasspaths(direction);
    if (dependencies.stream().noneMatch(TestTask::hasLauncher)) {
      throw new BuildException(
          "Put junit-platform-launcher, in your JUnit version, on the classpath", getLocation());
    }
    transform(classes, transformedClasses, dependencies);
    var testLinkClasspath = new ArrayList<File>();
    testLinkClasspath.add(transformedClasses);
    testLinkClasspath.addAll(dependencies);
    transform(testClasses, transformedTestClasses, testLinkClasspath);

    var java = new Java(this);
    java.setFork(true);
    java.setFailonerror(true);
    java.setClassname(RUNNER);
    var classpath = java.createClasspath();
    for (var file : List.of(transformedTestClasses, transformedClasses, runnerJar())) {
      classpath.setLocation(file);
    }
    dependencies.forEach(classpath::setLocation);
    if (!argLine.isBlank()) {
      java.createJvmarg().setLine(argLine);
    }
    java.createArg().setFile(transformedTestClasses);
    for (var include : includes.split(",")) {
      if (!include.isBlank()) {
        java.createArg().setValue(include.trim());
      }
    }
    for (var exclude : testExcludes.split(",")) {
      if (!exclude.isBlank()) {
        java.createArg().setValue("!" + exclude.trim());
      }
    }
    log("Running tests against " + direction.defaultClassifier() + " classes");
    java.execute();
  }

  private static boolean hasLauncher(File file) {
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

  private static File runnerJar() {
    var resource = TestTask.class.getClassLoader().getResource(RUNNER.replace('.', '/') + ".class");
    if (resource == null) {
      throw new BuildException("jackson-transformer-junit-runner is missing from the taskdef");
    }
    try {
      if ("jar".equals(resource.getProtocol())) {
        var connection = (JarURLConnection) resource.openConnection();
        return new File(connection.getJarFileURL().toURI());
      }
      var file = new File(resource.toURI());
      var depth = RUNNER.split("\\.").length;
      for (var i = 0; i < depth; i++) {
        file = file.getParentFile();
      }
      return file;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (URISyntaxException e) {
      throw new BuildException(e);
    }
  }
}
