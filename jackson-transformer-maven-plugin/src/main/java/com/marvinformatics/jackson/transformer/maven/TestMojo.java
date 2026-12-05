package com.marvinformatics.jackson.transformer.maven;

import com.marvinformatics.jackson.transformer.ClasspathEntry;
import com.marvinformatics.jackson.transformer.TestSettings;
import com.marvinformatics.jackson.transformer.TransformSettings;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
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
  void executeGoal() throws MojoExecutionException, MojoFailureException {
    var testSettings =
        new TestSettings(
            skipTests || skipTestCompilation || skipTransformedTests,
            includes,
            testExcludes,
            argLine);
    var build = project.getBuild();
    var testClasses = Path.of(build.getTestOutputDirectory());
    var transformation =
        createBuildToolFacade(TransformSettings.builder())
            .resolveTestTarget(testSettings, testClasses);
    if (transformation.isEmpty()) {
      return;
    }
    var target = transformation.get().target();
    var workDirectory = target.resolveWorkDirectory(Path.of(build.getDirectory()));
    var swap = createClasspathSwap(target, project.getArtifacts());
    var dependencies =
        swap.prependTargetJacksonToClasspath(resolveTargetJacksonEntries(swap, target));
    var runnerClasspath = new ArrayList<>(launcher(dependencies));
    runnerClasspath.add(getJunitRunnerArtifact().getFile().toPath());
    var plan =
        transformation
            .get()
            .transformAndPlanTests(
                testSettings,
                Path.of(build.getOutputDirectory()),
                testClasses,
                workDirectory,
                dependencies,
                runnerClasspath);
    runTransformedTests(
        plan.writeClasspathArgFileAndBuildJavaCommand(workDirectory.resolve("java.args")));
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
    return resolve(List.of("org.junit.platform:junit-platform-launcher:" + engine.getVersion()))
        .stream()
        .map(ClasspathEntry::file)
        .filter(p -> !dependencies.contains(p))
        .toList();
  }

  private Artifact getJunitRunnerArtifact() throws MojoExecutionException {
    var artifact = pluginArtifacts.get(RUNNER);
    if (artifact == null) {
      throw new MojoExecutionException("Plugin dependency missing: " + RUNNER);
    }
    return artifact;
  }

  private void runTransformedTests(List<String> command)
      throws MojoExecutionException, MojoFailureException {
    try {
      var testProcess =
          new ProcessBuilder(command)
              .directory(project.getBasedir())
              .redirectErrorStream(true)
              .start();
      try (var reader =
          new InputStreamReader(testProcess.getInputStream(), StandardCharsets.UTF_8)) {
        reader.transferTo(new LogWriter(getLog()));
      }
      var exitCode = testProcess.waitFor();
      if (exitCode != 0) {
        var failureMessage = "Tests failed against the transformed classes (exit " + exitCode + ")";
        if (testFailureIgnore) {
          getLog().error(failureMessage);
        } else {
          throw new MojoFailureException(failureMessage);
        }
      }
    } catch (IOException e) {
      throw new MojoExecutionException("Cannot run tests", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new MojoExecutionException("Interrupted while running tests", e);
    }
  }
}
