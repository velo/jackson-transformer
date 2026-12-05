package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildToolFacadeTest {

  private static final Coordinate DATABIND_2 =
      new Coordinate("com.fasterxml.jackson.core", "jackson-databind", "2.18.0");
  private static final Coordinate DATABIND_3 =
      new Coordinate("tools.jackson.core", "jackson-databind", "3.0.0");
  private static final TestSettings RUN_TESTS = new TestSettings(false, List.of(), List.of(), null);

  @TempDir Path temp;

  private final List<String> log = new ArrayList<>();

  @Test
  void given_jackson2Dependencies_when_resolveTransformTarget_then_jackson3WithDefaults() {
    var underTest = newFacadeCapturingLog(TransformSettings.createWithDefaults(), DATABIND_2);

    var target = underTest.resolveTransformTarget().map(TargetedTransformation::target);

    assertThat(target)
        .contains(
            new TargetJackson(
                Direction.TO_JACKSON_3,
                "jackson3",
                Direction.TO_JACKSON_3.readDefaultJacksonVersion()));
    assertThat(log).containsExactly("INFO Detected target: jackson3");
  }

  @Test
  void given_jackson3Dependencies_when_resolveTransformTarget_then_jackson2() {
    var underTest = newFacadeCapturingLog(TransformSettings.createWithDefaults(), DATABIND_3);

    var target = underTest.resolveTransformTarget().map(TargetedTransformation::target);

    assertThat(target)
        .contains(
            new TargetJackson(
                Direction.TO_JACKSON_2,
                "jackson2",
                Direction.TO_JACKSON_2.readDefaultJacksonVersion()));
  }

  @Test
  void given_explicitSettings_when_resolveTransformTarget_then_overrideDetectionSilently() {
    var settings =
        TransformSettings.builder()
            .targetJackson("2")
            .classifier("legacy")
            .targetJacksonVersion("2.17.0")
            .build();

    var target =
        newFacadeCapturingLog(settings, DATABIND_2)
            .resolveTransformTarget()
            .map(TargetedTransformation::target);

    assertThat(target).contains(new TargetJackson(Direction.TO_JACKSON_2, "legacy", "2.17.0"));
    assertThat(log).isEmpty();
  }

  @Test
  void given_noJacksonAndSkipWithoutJackson_when_resolveTransformTarget_then_skipped() {
    var settings = TransformSettings.builder().skipWithoutJackson(true).build();

    assertThat(newFacadeCapturingLog(settings).resolveTransformTarget()).isEmpty();
    assertThat(log)
        .containsExactly("INFO No jackson-core or jackson-databind dependency; skipping");
  }

  @Test
  void given_noJackson_when_resolveTransformTarget_then_failsNamingTheExplicitSetting() {
    var underTest = newFacadeCapturingLog(TransformSettings.createWithDefaults());

    assertThatThrownBy(underTest::resolveTransformTarget)
        .isInstanceOf(TransformationFailedException.class)
        .hasCauseInstanceOf(DirectionDetector.DirectionDetectionException.class)
        .hasMessageContainingAll("neither Jackson 2 nor Jackson 3", "<to>3</to>");
  }

  @Test
  void given_noJacksonDependencies_when_resolveTransformTarget_then_detectedFromClasses()
      throws Exception {
    var buildContext = newBuildContextCapturingLog().withDetectionClasses(Fixtures.input(temp));

    var target =
        new BuildToolFacade(TransformSettings.createWithDefaults(), buildContext)
            .resolveTransformTarget();

    assertThat(target.map(t -> t.target().direction())).contains(Direction.TO_JACKSON_3);
  }

  @Test
  void given_skipTests_when_resolveEachTarget_then_onlyTheTestTargetSkips() throws Exception {
    var underTest = newFacadeCapturingLog(TransformSettings.createWithDefaults(), DATABIND_2);
    var skipTests = new TestSettings(true, List.of(), List.of(), null);

    assertThat(underTest.resolveTestTarget(skipTests, Fixtures.input(temp))).isEmpty();
    assertThat(log).containsExactly("INFO Skipping tests against transformed classes");
    assertThat(underTest.resolveTransformTarget()).isPresent();
  }

  @Test
  void given_skipAll_when_resolveTransformTarget_then_skipped() {
    var settings = TransformSettings.builder().skipAll(true).build();

    assertThat(newFacadeCapturingLog(settings, DATABIND_2).resolveTransformTarget()).isEmpty();
    assertThat(log).containsExactly("INFO Skipping Jackson transformation");
  }

  @Test
  void given_noTestClasses_when_resolveTestTarget_then_skippedAfterDetection() {
    var underTest = newFacadeCapturingLog(TransformSettings.createWithDefaults(), DATABIND_2);

    assertThat(underTest.resolveTestTarget(RUN_TESTS, temp.resolve("missing"))).isEmpty();
    assertThat(log)
        .containsExactly("INFO Detected target: jackson3", "INFO No test classes to run");
  }

  @Test
  void given_linkError_when_transform_then_failsNamingTheFailOnLinkErrorOffSwitch()
      throws Exception {
    var underTest = newTransformationCapturingLog(TransformSettings.createWithDefaults());
    var input = Fixtures.input(temp);
    var output = temp.resolve("out");

    assertThatThrownBy(() -> underTest.transform(input, output, Fixtures.jackson3()))
        .isInstanceOf(TransformationFailedException.class)
        .hasMessage("Link check failed with 4 error(s); fix them, add excludes, or set off=false");
    assertThat(log).anyMatch(l -> l.startsWith("ERROR Link check: 4 error(s)"));
  }

  @Test
  void given_linkErrorWithoutFailOnLinkError_when_transform_then_outputWritten() throws Exception {
    var settings = TransformSettings.builder().failOnLinkError(false).build();
    var output = temp.resolve("out");

    newTransformationCapturingLog(settings)
        .transform(Fixtures.input(temp), output, Fixtures.jackson3());

    assertThat(output).isDirectory();
  }

  @Test
  void given_excludedLinkError_when_transform_then_reportedAsWarnings() throws Exception {
    var settings = TransformSettings.builder().excludes(List.of("**.UnsupportedFixture")).build();

    newTransformationCapturingLog(settings)
        .transform(Fixtures.input(temp), temp.resolve("out"), Fixtures.jackson3());

    assertThat(log)
        .anyMatch(l -> l.startsWith("LINK_REPORT_WARNINGS Link check: 0 error(s), 4 warning(s)"))
        .noneMatch(l -> l.startsWith("ERROR"));
  }

  @Test
  void given_testClasses_when_transformAndPlanTests_then_planRunsTransformedTestsWithFilters()
      throws Exception {
    var settings = TransformSettings.builder().failOnLinkError(false).build();
    var testSettings = new TestSettings(false, List.of(".*Test"), List.of(".*Slow"), " -Xmx1g ");
    var mainClasses = Fixtures.input(temp.resolve("main"));
    var testClasses = Fixtures.input(temp.resolve("tests"));
    var workDirectory = temp.resolve("work");
    var runnerJar = temp.resolve("runner.jar");

    var plan =
        newTransformationCapturingLog(settings)
            .transformAndPlanTests(
                testSettings,
                mainClasses,
                testClasses,
                workDirectory,
                Fixtures.jackson3(),
                List.of(runnerJar));

    var expectedClasspath = new ArrayList<Path>();
    expectedClasspath.add(workDirectory.resolve("test-classes"));
    expectedClasspath.add(workDirectory.resolve("classes"));
    expectedClasspath.addAll(Fixtures.jackson3());
    expectedClasspath.add(runnerJar);
    assertThat(plan.classpath()).containsExactlyElementsOf(expectedClasspath);
    assertThat(plan.argLine()).isEqualTo("-Xmx1g");
    assertThat(plan.runnerArguments())
        .containsExactly(workDirectory.resolve("test-classes").toString(), ".*Test", "!.*Slow");
    assertThat(log).contains("INFO Running tests against jackson3 classes");
  }

  private BuildToolFacade newFacadeCapturingLog(
      TransformSettings settings, Coordinate... dependencies) {
    return new BuildToolFacade(
        settings, newBuildContextCapturingLog().withDependencies(List.of(dependencies)));
  }

  private TargetedTransformation newTransformationCapturingLog(TransformSettings settings) {
    return new BuildToolFacade(settings, newBuildContextCapturingLog())
        .bind(new TargetJackson(Direction.TO_JACKSON_3, "jackson3", "3.0.0"));
  }

  private BuildContext newBuildContextCapturingLog() {
    return BuildContext.of("off=false", (level, message) -> log.add(level + " " + message));
  }
}
