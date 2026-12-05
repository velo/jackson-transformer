package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;

import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import com.marvinformatics.jackson.transformer.JacksonArtifacts.Swap;
import java.util.List;
import org.junit.jupiter.api.Test;

class JacksonArtifactsTest {

  @Test
  void given_jackson2Databind_when_swappedTo3_then_replacedByToolsJackson() {
    assertThat(
            JacksonArtifacts.swap(
                Direction.TO_JACKSON_3, "com.fasterxml.jackson.core", "jackson-databind"))
        .isEqualTo(new Swap.Replace("tools.jackson.core", "jackson-databind"));
  }

  @Test
  void given_annotations_when_swapped_then_kept() {
    assertThat(
            JacksonArtifacts.swap(
                Direction.TO_JACKSON_3, "com.fasterxml.jackson.core", "jackson-annotations"))
        .isEqualTo(new Swap.Keep());
  }

  @Test
  void given_javaTimeModule_when_swappedTo3_then_droppedAsBuiltIn() {
    assertThat(
            JacksonArtifacts.swap(
                Direction.TO_JACKSON_3,
                "com.fasterxml.jackson.datatype",
                "jackson-datatype-jsr310"))
        .isEqualTo(new Swap.Drop());
  }

  @Test
  void given_jackson3Yaml_when_swappedTo2_then_replacedByFasterxml() {
    assertThat(
            JacksonArtifacts.swap(
                Direction.TO_JACKSON_2, "tools.jackson.dataformat", "jackson-dataformat-yaml"))
        .isEqualTo(new Swap.Replace("com.fasterxml.jackson.dataformat", "jackson-dataformat-yaml"));
  }

  @Test
  void given_unrelatedArtifact_when_swapped_then_kept() {
    assertThat(JacksonArtifacts.swap(Direction.TO_JACKSON_3, "org.slf4j", "slf4j-api"))
        .isEqualTo(new Swap.Keep());
  }

  @Test
  void given_jackson2Coordinates_when_counterpartsFor3_then_databindAndReplacedArtifactsOnly() {
    var coordinates =
        List.of(
            new Coordinate("com.fasterxml.jackson.dataformat", "jackson-dataformat-yaml", "2.18.0"),
            new Coordinate("com.fasterxml.jackson.datatype", "jackson-datatype-jsr310", "2.18.0"),
            new Coordinate("com.fasterxml.jackson.core", "jackson-annotations", "2.18.0"),
            new Coordinate("org.slf4j", "slf4j-api", "2.0.0"));

    var counterparts = JacksonArtifacts.counterparts(Direction.TO_JACKSON_3, coordinates);

    assertThat(counterparts)
        .containsExactly(
            "tools.jackson.core:jackson-databind",
            "tools.jackson.dataformat:jackson-dataformat-yaml");
  }

  @Test
  void given_requestedModules_when_findTargetModule_then_replacedDroppedOrKept() {
    assertThat(
            JacksonArtifacts.findTargetModule(
                Direction.TO_JACKSON_3,
                "com.fasterxml.jackson.datatype",
                "jackson-datatype-jsr310"))
        .contains("tools.jackson.core:jackson-databind");
    assertThat(
            JacksonArtifacts.findTargetModule(
                Direction.TO_JACKSON_2, "tools.jackson.core", "jackson-core"))
        .contains("com.fasterxml.jackson.core:jackson-core");
    assertThat(JacksonArtifacts.findTargetModule(Direction.TO_JACKSON_3, "com.google", "guava"))
        .isEmpty();
  }
}
