package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TestPlanTest {

  @TempDir Path temp;

  @Test
  void given_plan_when_writeClasspathArgFileAndBuildJavaCommand_then_argLineArgFileAndMainClass()
      throws Exception {
    var underTest =
        new TestPlan(List.of(Path.of("a.jar"), Path.of("a.jar")), "-Xmx1g -ea", List.of("tests"));
    var classpathArgFile = temp.resolve("java.args");

    var javaCommand = underTest.writeClasspathArgFileAndBuildJavaCommand(classpathArgFile);

    assertThat(javaCommand)
        .endsWith("-Xmx1g", "-ea", "@" + classpathArgFile, TestPlan.MAIN_CLASS, "tests");
    assertThat(Files.readAllLines(classpathArgFile)).containsExactly("-cp", "\"a.jar\"");
  }
}
