package com.marvinformatics.jackson.transformer.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JacksonTransformerPluginFunctionalTest {

  @TempDir Path project;

  @BeforeEach
  void setUp() throws IOException {
    write("settings.gradle.kts", "rootProject.name = \"sample\"\n");
    write(
        "build.gradle.kts",
        """
        plugins {
            java
            id("com.marvinformatics.jackson-transformer")
        }

        version = "1.0"

        repositories { mavenCentral() }

        dependencies {
            implementation("com.fasterxml.jackson.core:jackson-databind:%s")
            testImplementation(platform("org.junit:junit-bom:6.1.3"))
            testImplementation("org.junit.jupiter:junit-jupiter")
            testRuntimeOnly("org.junit.platform:junit-platform-launcher")
        }

        tasks.named<Test>("jacksonTest") {
            systemProperty("expected.mapper.package", "tools.jackson.databind")
        }

        tasks.test { useJUnitPlatform() }
        """
            .formatted(System.getProperty("jackson2.version")));
    write(
        "src/main/java/sample/Names.java",
        """
        package sample;

        import com.fasterxml.jackson.core.JsonProcessingException;
        import com.fasterxml.jackson.databind.ObjectMapper;
        import java.util.ArrayList;
        import java.util.List;

        public class Names {
          public List<String> of(String json) throws JsonProcessingException {
            var names = new ArrayList<String>();
            new ObjectMapper().readTree(json).fieldNames().forEachRemaining(names::add);
            return names;
          }
        }
        """);
    write(
        "src/test/java/sample/NamesTest.java",
        """
        package sample;

        import static org.junit.jupiter.api.Assertions.assertEquals;

        import com.fasterxml.jackson.databind.ObjectMapper;
        import java.util.List;
        import org.junit.jupiter.api.Test;

        class NamesTest {
          @Test
          void names() throws Exception {
            assertEquals(List.of("a", "b"), new Names().of("{\\"a\\":1,\\"b\\":2}"));
          }

          @Test
          void runtime() {
            var expected =
                System.getProperty("expected.mapper.package", "com.fasterxml.jackson.databind");
            assertEquals(expected, new ObjectMapper().getClass().getPackageName());
          }
        }
        """);
  }

  @Test
  void given_jackson2Project_when_build_then_jackson3JarIsBuiltAndTestsPassOnJackson3() {
    var result =
        GradleRunner.create()
            .withProjectDir(project.toFile())
            .withPluginClasspath()
            .withArguments("build", "--stacktrace")
            .forwardOutput()
            .build();

    assertThat(result.task(":jacksonTransformJar").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(result.task(":jacksonTest").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(project.resolve("build/libs/sample-1.0-jackson3.jar")).isRegularFile();
    assertThat(project.resolve("build/test-results/jacksonTest")).isDirectory();
  }

  private void write(String path, String content) throws IOException {
    var file = project.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }
}
