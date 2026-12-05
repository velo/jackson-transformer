package com.marvinformatics.jackson.transformer.maven;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;

/** Runs the project's own unit tests against its transformed classes and the target Jackson. */
@Mojo(
    name = "test",
    defaultPhase = LifecyclePhase.INTEGRATION_TEST,
    requiresDependencyResolution = ResolutionScope.TEST,
    threadSafe = true)
public class TestMojo extends AbstractJacksonMojo {

  private static final String RUNNER =
      "com.marvinformatics.jackson:jackson-transformer-junit-runner";
  private static final String RUNNER_MAIN =
      "com.marvinformatics.jackson.transformer.junit.TransformedTestRunner";

  /** Skip tests, like Surefire. */
  @Parameter(property = "skipTests", defaultValue = "false")
  boolean skipTests;

  /** Skip only the tests against transformed classes. */
  @Parameter(property = "jackson-transformer.test.skip", defaultValue = "false")
  boolean skipTransformedTests;

  /** Skip compiling and running tests, like Surefire. */
  @Parameter(property = "maven.test.skip", defaultValue = "false")
  boolean skipTestCompilation;

  /**
   * Class name regular expressions of the tests to run; defaults to JUnit's standard pattern;
   * comma-separated as a user property.
   */
  @Parameter(property = "jackson-transformer.includes")
  List<String> includes = new ArrayList<>();

  /**
   * Class name regular expressions of tests not to run against the transformed classes, such as
   * tests that bind a library still on the source major; comma-separated as a user property.
   */
  @Parameter(property = "jackson-transformer.testExcludes")
  List<String> testExcludes = new ArrayList<>();

  /** Extra JVM arguments for the forked test JVM. */
  @Parameter(property = "jackson-transformer.argLine")
  String argLine;

  /** Report test failures without failing the build. */
  @Parameter(property = "jackson-transformer.testFailureIgnore", defaultValue = "false")
  boolean testFailureIgnore;

  @Parameter(defaultValue = "${plugin.artifactMap}", readonly = true, required = true)
  Map<String, Artifact> pluginArtifacts;

  @Override
  public void execute() throws MojoExecutionException, MojoFailureException {
    if (skip || skipTests || skipTestCompilation || skipTransformedTests) {
      getLog().info("Skipping tests against transformed classes");
      return;
    }
    if (noJackson()) {
      return;
    }
    var build = project.getBuild();
    var classes = Path.of(build.getOutputDirectory());
    var testClasses = Path.of(build.getTestOutputDirectory());
    if (!Files.isDirectory(testClasses)) {
      getLog().info("No test classes to run");
      return;
    }
    var work =
        Path.of(build.getDirectory())
            .resolve("jackson-transformer")
            .resolve(direction().defaultClassifier());
    var transformedClasses = work.resolve("classes");
    var transformedTestClasses = work.resolve("test-classes");
    var dependencies = combineTargetAndSourceClasspaths(project.getArtifacts());
    if (Files.isDirectory(classes)) {
      transform(classes, transformedClasses, dependencies);
    }
    var testLinkClasspath = new ArrayList<Path>();
    testLinkClasspath.add(transformedClasses);
    testLinkClasspath.addAll(dependencies);
    transform(testClasses, transformedTestClasses, testLinkClasspath);

    var classpath = new ArrayList<Path>();
    classpath.add(transformedTestClasses);
    classpath.add(transformedClasses);
    classpath.addAll(dependencies);
    classpath.addAll(launcher(dependencies));
    classpath.add(pluginArtifact(RUNNER).getFile().toPath());
    run(work, classpath, transformedTestClasses);
  }

  private List<Path> launcher(List<Path> dependencies) throws MojoExecutionException {
    var engine =
        project.getArtifacts().stream()
            .filter(a -> "org.junit.platform".equals(a.getGroupId()))
            .filter(a -> "junit-platform-engine".equals(a.getArtifactId()))
            .findFirst()
            .orElseThrow(
                () ->
                    new MojoExecutionException(
                        "The test goal needs JUnit Platform tests (junit-platform-engine)"));
    var resolved =
        resolve(List.of("org.junit.platform:junit-platform-launcher:" + engine.getVersion()));
    return resolved.values().stream().filter(p -> !dependencies.contains(p)).toList();
  }

  private Artifact pluginArtifact(String key) throws MojoExecutionException {
    var artifact = pluginArtifacts.get(key);
    if (artifact == null) {
      throw new MojoExecutionException("Plugin dependency missing: " + key);
    }
    return artifact;
  }

  private void run(Path work, List<Path> classpath, Path testClasses)
      throws MojoExecutionException, MojoFailureException {
    try {
      var argFile = work.resolve("java.args");
      var lines = new ArrayList<String>();
      lines.add("-cp");
      lines.add(quote(joined(classpath)));
      Files.write(argFile, lines, StandardCharsets.UTF_8);
      var command = new ArrayList<String>();
      command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
      if (argLine != null && !argLine.isBlank()) {
        command.addAll(List.of(argLine.trim().split("\\s+")));
      }
      command.add("@" + argFile);
      command.add(RUNNER_MAIN);
      command.add(testClasses.toString());
      command.addAll(includes);
      testExcludes.forEach(e -> command.add("!" + e));
      getLog().info("Running tests against " + direction().defaultClassifier() + " classes");
      var process =
          new ProcessBuilder(command)
              .directory(project.getBasedir())
              .redirectErrorStream(true)
              .start();
      try (var reader = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)) {
        reader.transferTo(new LogWriter(getLog()));
      }
      var exit = process.waitFor();
      if (exit != 0) {
        var message = "Tests failed against the transformed classes (exit " + exit + ")";
        if (testFailureIgnore) {
          getLog().error(message);
        } else {
          throw new MojoFailureException(message);
        }
      }
    } catch (IOException e) {
      throw new MojoExecutionException("Cannot run tests", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new MojoExecutionException("Interrupted while running tests", e);
    }
  }

  private static String quote(String value) {
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }
}
