package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;

import com.marvinformatics.jackson.transformer.JacksonArtifacts.Swap;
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
}
