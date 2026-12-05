package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;

import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import com.marvinformatics.jackson.transformer.JacksonTransformation.Goal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JacksonTransformationTest {

  private static final Coordinate DATABIND_2 =
      new Coordinate("com.fasterxml.jackson.core", "jackson-databind", "2.18.0");
  private static final Coordinate DATABIND_3 =
      new Coordinate("tools.jackson.core", "jackson-databind", "3.0.0");

  @TempDir Path temp;

  private final List<String> log = new ArrayList<>();

  @Test
  void given_jackson2Dependencies_when_target_then_jackson3WithDefaultClassifierAndVersion() {
    var underTest = transformation(TransformSettings.defaults(), List.of(DATABIND_2));

    var target = underTest.target(Goal.TRANSFORM);

    assertThat(target)
        .isEqualTo(
            new Outcome.Done<>(
                new Target(
                    Direction.TO_JACKSON_3,
                    "jackson3",
                    TransformSettings.defaultJacksonVersion(Direction.TO_JACKSON_3))));
    assertThat(log).containsExactly("INFO Detected target: jackson3");
  }

  @Test
  void given_jackson3Dependencies_when_target_then_jackson2() {
    var underTest = transformation(TransformSettings.defaults(), List.of(DATABIND_3));

    var target = underTest.target(Goal.TRANSFORM);

    assertThat(target)
        .isEqualTo(
            new Outcome.Done<>(
                new Target(
                    Direction.TO_JACKSON_2,
                    "jackson2",
                    TransformSettings.defaultJacksonVersion(Direction.TO_JACKSON_2))));
  }

  @Test
  void given_explicitSettings_when_target_then_overrideDetectionSilently() {
    var settings =
        TransformSettings.builder().to("2").classifier("legacy").jacksonVersion("2.17.0").build();
    var underTest = transformation(settings, List.of(DATABIND_2));

    var target = underTest.target(Goal.TRANSFORM);

    assertThat(target)
        .isEqualTo(new Outcome.Done<>(new Target(Direction.TO_JACKSON_2, "legacy", "2.17.0")));
    assertThat(log).isEmpty();
  }

  @Test
  void given_noJacksonAndSkipWithoutJackson_when_target_then_skipped() {
    var settings = TransformSettings.builder().skipWithoutJackson(true).build();

    var target = transformation(settings, List.of()).target(Goal.TRANSFORM);

    assertThat(target)
        .isEqualTo(
            new Outcome.Skipped<>("No jackson-core or jackson-databind dependency; skipping"));
  }

  @Test
  void given_noJackson_when_target_then_failsNamingTheExplicitSetting() {
    var target = transformation(TransformSettings.defaults(), List.of()).target(Goal.TRANSFORM);

    assertThat(target).isInstanceOf(Outcome.Failed.class);
    assertThat(((Outcome.Failed<Target>) target).message())
        .contains("neither Jackson 2 nor Jackson 3", "<to>3</to>");
  }

  @Test
  void given_noJacksonDependencies_when_target_then_detectedFromClasses() throws Exception {
    var context = context().withDetectionClasses(Fixtures.input(temp));

    var target =
        new JacksonTransformation(TransformSettings.defaults(), context).target(Goal.TRANSFORM);

    assertThat(target.orThrow(IllegalStateException::new))
        .map(Target::direction)
        .contains(Direction.TO_JACKSON_3);
  }

  @Test
  void given_skipTests_when_targetPerGoal_then_onlyTheTestGoalSkips() {
    var settings = TransformSettings.builder().skipTests(true).build();
    var underTest = transformation(settings, List.of(DATABIND_2));

    assertThat(underTest.target(Goal.TEST))
        .isEqualTo(new Outcome.Skipped<>("Skipping tests against transformed classes"));
    assertThat(underTest.target(Goal.TRANSFORM)).isInstanceOf(Outcome.Done.class);
  }

  @Test
  void given_skip_when_transformGoal_then_skipped() {
    var settings = TransformSettings.builder().skip(true).build();

    assertThat(transformation(settings, List.of(DATABIND_2)).target(Goal.TRANSFORM))
        .isEqualTo(new Outcome.Skipped<>("Skipping Jackson transformation"));
  }

  @Test
  void given_linkError_when_transform_then_failsWithTheToolsSetting() throws Exception {
    var underTest = transformation(TransformSettings.defaults(), List.of());

    var outcome =
        underTest.transform(
            Direction.TO_JACKSON_3, Fixtures.input(temp), temp.resolve("out"), Fixtures.jackson3());

    assertThat(outcome)
        .isEqualTo(
            new Outcome.Failed<>(
                "Link check failed with 4 error(s); fix them, add excludes, or set off=false"));
    assertThat(log).anyMatch(l -> l.startsWith("ERROR Link check: 4 error(s)"));
  }

  @Test
  void given_linkErrorWithoutFailOnLinkError_when_transform_then_doneAndOutputWritten()
      throws Exception {
    var settings = TransformSettings.builder().failOnLinkError(false).build();
    var output = temp.resolve("out");

    var outcome =
        transformation(settings, List.of())
            .transform(Direction.TO_JACKSON_3, Fixtures.input(temp), output, Fixtures.jackson3());

    assertThat(outcome).isEqualTo(new Outcome.Done<>(output));
    assertThat(output).isDirectory();
  }

  @Test
  void given_excludedLinkError_when_transform_then_reportedAsNotice() throws Exception {
    var settings = TransformSettings.builder().excludes(List.of("**.UnsupportedFixture")).build();

    var outcome =
        transformation(settings, List.of())
            .transform(
                Direction.TO_JACKSON_3,
                Fixtures.input(temp),
                temp.resolve("out"),
                Fixtures.jackson3());

    assertThat(outcome).isInstanceOf(Outcome.Done.class);
    assertThat(log)
        .anyMatch(l -> l.startsWith("NOTICE Link check: 0 error(s), 4 warning(s)"))
        .noneMatch(l -> l.startsWith("ERROR"));
  }

  @Test
  void given_testClasses_when_test_then_planRunsTransformedTestsWithFilters() throws Exception {
    var settings =
        TransformSettings.builder()
            .failOnLinkError(false)
            .includes(List.of(".*Test"))
            .testExcludes(List.of(".*Slow"))
            .argLine(" -Xmx1g  -ea ")
            .build();
    var classes = Fixtures.input(temp.resolve("main"));
    var testClasses = Fixtures.input(temp.resolve("tests"));
    var work = temp.resolve("work");
    var runner = temp.resolve("runner.jar");
    var target = new Target(Direction.TO_JACKSON_3, "jackson3", "3.0.0");

    var underTest = new JacksonTransformation(settings, context().withTestClasses(testClasses));

    var plan =
        underTest
            .test(target, classes, work, Fixtures.jackson3(), List.of(runner))
            .orThrow(IllegalStateException::new)
            .orElseThrow();

    var classpath = new ArrayList<Path>();
    classpath.add(work.resolve("test-classes"));
    classpath.add(work.resolve("classes"));
    classpath.addAll(Fixtures.jackson3());
    classpath.add(runner);
    assertThat(plan.classpath()).containsExactlyElementsOf(classpath);
    assertThat(plan.arguments())
        .containsExactly(work.resolve("test-classes").toString(), ".*Test", "!.*Slow");
    assertThat(plan.command(temp.resolve("java.args")))
        .containsSubsequence("-Xmx1g", "-ea", "@" + temp.resolve("java.args"), TestPlan.MAIN_CLASS);
    assertThat(Files.readString(temp.resolve("java.args"))).startsWith("-cp");
    assertThat(log).contains("INFO Running tests against jackson3 classes");
  }

  @Test
  void given_noTestClasses_when_testTarget_then_skippedAfterDetection() {
    var context =
        context().withDependencies(List.of(DATABIND_2)).withTestClasses(temp.resolve("missing"));

    var target = new JacksonTransformation(TransformSettings.defaults(), context).target(Goal.TEST);

    assertThat(target).isEqualTo(new Outcome.Skipped<>("No test classes to run"));
    assertThat(log)
        .containsExactly("INFO Detected target: jackson3", "INFO No test classes to run");
  }

  @Test
  void given_jackson2Classpath_when_swapped_then_targetModulesResolvedAndSourceDropped() {
    var guava = ClasspathEntry.of(new Coordinate("com.google", "guava", "33"), Path.of("g.jar"));
    var databind = ClasspathEntry.of(DATABIND_2, Path.of("d2.jar"));
    var annotations =
        ClasspathEntry.of(
            new Coordinate("com.fasterxml.jackson.core", "jackson-annotations", "2.18"),
            Path.of("a.jar"));

    var underTest =
        ClasspathSwap.of(Direction.TO_JACKSON_3, List.of(guava, databind, annotations), false);

    assertThat(underTest.targetModules()).containsExactly("tools.jackson.core:jackson-databind");
    assertThat(
            underTest.classpath(
                List.of(ClasspathEntry.of(DATABIND_3, Path.of("d3.jar")), annotations)))
        .containsExactly(Path.of("d3.jar"), Path.of("a.jar"), Path.of("g.jar"));
    assertThat(ClasspathSwap.of(Direction.TO_JACKSON_3, List.of(databind), true).kept())
        .containsExactly(databind);
  }

  @Test
  void given_requestedModules_when_substituted_then_replacedDroppedOrKept() {
    assertThat(
            ClasspathSwap.substitute(
                Direction.TO_JACKSON_3,
                "com.fasterxml.jackson.datatype",
                "jackson-datatype-jsr310"))
        .contains("tools.jackson.core:jackson-databind");
    assertThat(
            ClasspathSwap.substitute(Direction.TO_JACKSON_2, "tools.jackson.core", "jackson-core"))
        .contains("com.fasterxml.jackson.core:jackson-core");
    assertThat(ClasspathSwap.substitute(Direction.TO_JACKSON_3, "com.google", "guava")).isEmpty();
  }

  @Test
  void given_commaSeparatedValue_when_split_then_blankEntriesDropped() {
    assertThat(TransformSettings.split(" a, ,b ,")).containsExactly("a", "b");
    assertThat(TransformSettings.defaults().failOnLinkError()).isTrue();
  }

  private JacksonTransformation transformation(
      TransformSettings settings, List<Coordinate> dependencies) {
    return new JacksonTransformation(settings, context().withDependencies(dependencies));
  }

  private BuildContext context() {
    return BuildContext.of("off=false", (level, message) -> log.add(level + " " + message));
  }
}
