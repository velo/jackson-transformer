package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import com.marvinformatics.jackson.transformer.DirectionDetector.DirectionDetectionException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DirectionDetectorTest {

  @TempDir Path temp;

  @Test
  void given_jackson2Databind_when_fromDependencies_then_targetsJackson3() {
    assertThat(
            DirectionDetector.fromDependencies(
                List.of(
                    new Coordinate("org.slf4j", "slf4j-api", "2.0.17"),
                    new Coordinate("com.fasterxml.jackson.core", "jackson-databind", "2.18.2"))))
        .isEqualTo(Direction.TO_JACKSON_3);
  }

  @Test
  void given_jackson3WithSharedAnnotations_when_fromDependencies_then_targetsJackson2() {
    assertThat(
            DirectionDetector.fromDependencies(
                List.of(
                    new Coordinate("tools.jackson.core", "jackson-databind", "3.0.1"),
                    new Coordinate("tools.jackson.core", "jackson-core", "3.0.1"),
                    new Coordinate("com.fasterxml.jackson.core", "jackson-annotations", "2.20"))))
        .isEqualTo(Direction.TO_JACKSON_2);
  }

  @Test
  void given_versionContradictingGroup_when_fromDependencies_then_versionDecides() {
    assertThat(
            DirectionDetector.fromDependencies(
                List.of(new Coordinate("com.fasterxml.jackson.core", "jackson-core", "3.0.0"))))
        .isEqualTo(Direction.TO_JACKSON_2);
  }

  @Test
  void given_bothMajors_when_fromDependencies_then_failsAskingForExplicitTarget() {
    assertThatThrownBy(
            () ->
                DirectionDetector.fromDependencies(
                    List.of(
                        new Coordinate("com.fasterxml.jackson.core", "jackson-core", "2.18.2"),
                        new Coordinate("tools.jackson.core", "jackson-core", "3.0.1"))))
        .isInstanceOf(DirectionDetectionException.class)
        .hasMessageContaining("both Jackson 2 (com.fasterxml.jackson.core:jackson-core:2.18.2)")
        .hasMessageContaining("Set the target explicitly");
  }

  @Test
  void given_onlyAnnotations_when_findFromDependencies_then_empty() {
    assertThat(
            DirectionDetector.findFromDependencies(
                List.of(
                    new Coordinate("com.fasterxml.jackson.core", "jackson-annotations", "2.20"))))
        .isEmpty();
  }

  @Test
  void given_noJackson_when_fromDependencies_then_fails() {
    assertThatThrownBy(
            () ->
                DirectionDetector.fromDependencies(
                    List.of(new Coordinate("org.slf4j", "slf4j-api", "2.0.17"))))
        .isInstanceOf(DirectionDetectionException.class)
        .hasMessageContaining("neither Jackson 2 nor Jackson 3");
  }

  @Test
  void given_jacksonJars_when_dependenciesOf_then_readsPomProperties() {
    var jars = new ArrayList<>(Fixtures.jackson3());
    jars.add(Fixtures.jarOf("org.junit.jupiter.api.Test"));

    var dependencies = DirectionDetector.dependenciesOf(jars);

    assertThat(dependencies)
        .extracting(Coordinate::groupId, Coordinate::artifactId)
        .containsExactlyInAnyOrder(
            tuple("tools.jackson.core", "jackson-databind"),
            tuple("tools.jackson.core", "jackson-core"));
    assertThat(DirectionDetector.fromDependencies(dependencies)).isEqualTo(Direction.TO_JACKSON_2);
  }

  @Test
  void given_jarWithoutPomProperties_when_dependenciesOf_then_readsFileName() throws Exception {
    var jar = temp.resolve("jackson-databind-2.18.2.jar");
    JarSupport.zip(Fixtures.input(temp), jar);

    assertThat(DirectionDetector.dependenciesOf(List.of(jar)))
        .containsExactly(new Coordinate("com.fasterxml.jackson.core", "jackson-databind", "2.x"));
  }

  @Test
  void given_jackson2Classes_when_fromClasses_then_targetsJackson3() throws Exception {
    assertThat(DirectionDetector.fromClasses(Fixtures.input(temp)))
        .isEqualTo(Direction.TO_JACKSON_3);
  }

  @Test
  void given_jackson3Jar_when_fromClasses_then_targetsJackson2() throws Exception {
    var jackson3 = temp.resolve("jackson3");
    JacksonTransformer.builder(Direction.TO_JACKSON_3)
        .classpath(Fixtures.jackson3())
        .build()
        .transform(Fixtures.input(temp), jackson3);
    var jar = temp.resolve("jackson3.jar");
    JarSupport.zip(jackson3, jar);

    assertThat(DirectionDetector.fromClasses(jar)).isEqualTo(Direction.TO_JACKSON_2);
  }

  @Test
  void given_classesWithoutJackson_when_fromClasses_then_fails() throws Exception {
    var classes = temp.resolve("plain");
    var source = Fixtures.jarOf(DirectionDetectorTest.class.getName());
    var name = DirectionDetectorTest.class.getName().replace('.', '/') + ".class";
    Files.createDirectories(classes.resolve(name).getParent());
    Files.copy(source.resolve(name), classes.resolve(name));

    assertThatThrownBy(() -> DirectionDetector.fromClasses(classes))
        .isInstanceOf(DirectionDetectionException.class)
        .hasMessageContaining("neither");
  }
}
