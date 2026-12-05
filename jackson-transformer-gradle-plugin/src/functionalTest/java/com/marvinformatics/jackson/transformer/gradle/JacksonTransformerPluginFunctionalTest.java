package com.marvinformatics.jackson.transformer.gradle;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.testkit.runner.TaskOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JacksonTransformerPluginFunctionalTest {

  private static final String JACKSON_2 =
      "com.fasterxml.jackson.core:jackson-databind:" + System.getProperty("jackson2.version");
  private static final String JACKSON_3 =
      "tools.jackson.core:jackson-databind:" + System.getProperty("jackson3.version");

  @TempDir Path project;

  @Test
  void given_jackson2Project_when_build_then_jackson3JarIsBuiltAndTestsPassOnJackson3()
      throws IOException {
    write(JACKSON_2, "com.fasterxml.jackson", "fieldNames().forEachRemaining(names::add)");

    var result = build("build");

    assertThat(result.task(":jacksonTransformJar").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(result.task(":jacksonTest").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(project.resolve("build/libs/sample-1.0-jackson3.jar")).isRegularFile();
    assertThat(jacksonTestOutput()).contains("mapper=tools.jackson.databind");
  }

  @Test
  void given_jackson3Project_when_build_then_jackson2JarIsBuiltAndTestsPassOnJackson2()
      throws IOException {
    write(JACKSON_3, "tools.jackson", "propertyNames().forEach(names::add)");

    var result = build("build");

    assertThat(result.task(":jacksonTransformJar").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(result.task(":jacksonTest").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(project.resolve("build/libs/sample-1.0-jackson2.jar")).isRegularFile();
    assertThat(jacksonTestOutput()).contains("mapper=com.fasterxml.jackson.databind");
  }

  @Test
  void given_projectWithoutJackson_when_build_then_failsAskingForExplicitTarget()
      throws IOException {
    write("org.slf4j:slf4j-api:2.0.17", null, null);

    var result =
        GradleRunner.create()
            .withProjectDir(project.toFile())
            .withPluginClasspath()
            .withArguments("jacksonTransformJar")
            .buildAndFail();

    assertThat(result.getOutput())
        .contains("neither Jackson 2 nor Jackson 3", "jacksonTransformer.to");
  }

  @Test
  void given_settingsPluginOnMultiProject_when_build_then_onlyJacksonProjectsAreTransformed()
      throws IOException {
    write(
        "settings.gradle.kts",
        """
        plugins { id("com.marvinformatics.jackson-transformer.settings") }

        rootProject.name = "multi"
        include("j2", "j3", "plain", "skipped", "legacy")
        """);
    write(
        "build.gradle.kts",
        """
        subprojects {
            apply(plugin = "java")
            version = "1.0"
            repositories { mavenCentral() }
            dependencies {
                "testImplementation"(platform("org.junit:junit-bom:6.1.3"))
                "testImplementation"("org.junit.jupiter:junit-jupiter")
                "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
            }
            tasks.named<Test>("test") { useJUnitPlatform() }
        }
        """);
    subproject("j2", JACKSON_2);
    sources("j2/", "com.fasterxml.jackson", "fieldNames().forEachRemaining(names::add)");
    subproject("j3", JACKSON_3);
    sources("j3/", "tools.jackson", "propertyNames().forEach(names::add)");
    subproject("plain", "org.slf4j:slf4j-api:2.0.17");
    sources("plain/", null, null);
    subproject("skipped", JACKSON_2);
    sources("skipped/", "com.fasterxml.jackson", "fieldNames().forEachRemaining(names::add)");
    write("skipped/gradle.properties", "jackson-transformer.skip=true\n");
    subproject("legacy", JACKSON_2);
    write("legacy/gradle.properties", "jackson-transformer.skip=true\n");
    write(
        "legacy/src/main/java/legacy/LegacyJson.java",
        """
        package legacy;

        import com.fasterxml.jackson.databind.ObjectMapper;

        public class LegacyJson {
          public static String serializeToJson(Object objectToSerialize) throws Exception {
            return new ObjectMapper().writeValueAsString(objectToSerialize);
          }
        }
        """);
    write(
        "j2/build.gradle.kts",
        "dependencies {\n"
            + "    \"implementation\"(\"" + JACKSON_2 + "\")\n"
            + "    \"testImplementation\"(project(\":legacy\"))\n"
            + "}\n");
    write(
        "j2/src/test/java/sample/LegacyTest.java",
        """
        package sample;

        import static org.junit.jupiter.api.Assertions.assertEquals;

        import java.util.Map;
        import legacy.LegacyJson;
        import org.junit.jupiter.api.Test;

        class LegacyTest {
          @Test
          void given_skippedLibraryOnJackson2_when_transformedModuleCallsIt_then_itStillWritesJson()
              throws Exception {
            assertEquals("{\\"a\\":1}", LegacyJson.serializeToJson(Map.of("a", 1)));
          }
        }
        """);
    write(
        "j2/src/main/java/sample/Unsupported.java",
        """
        package sample;

        import com.fasterxml.jackson.databind.ObjectMapper;
        import com.fasterxml.jackson.databind.SerializationFeature;

        public class Unsupported {
          public ObjectMapper enableIndentOutput(ObjectMapper mapper) {
            return mapper.enable(SerializationFeature.INDENT_OUTPUT);
          }
        }
        """);

    var result = build("build", "-Pjackson-transformer.excludes=sample/Unsupported*");

    assertThat(result.task(":j2:jacksonTest").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(result.task(":j3:jacksonTest").getOutcome()).isEqualTo(TaskOutcome.SUCCESS);
    assertThat(result.task(":plain:jacksonTransformJar")).isNull();
    assertThat(result.task(":skipped:jacksonTransformJar")).isNull();
    assertThat(project.resolve("j2/build/libs/j2-1.0-jackson3.jar")).isRegularFile();
    assertThat(project.resolve("j3/build/libs/j3-1.0-jackson2.jar")).isRegularFile();
    assertThat(jacksonTestOutput("j2/")).contains("mapper=tools.jackson.databind");
    assertThat(result.getOutput()).contains("WARNING sample.Unsupported");
    assertThat(jacksonTestOutput("j3/")).contains("mapper=com.fasterxml.jackson.databind");
  }

  private void subproject(String name, String dependency) throws IOException {
    write(name + "/build.gradle.kts", "dependencies { \"implementation\"(\"" + dependency + "\") }\n");
  }

  private BuildResult build(String... arguments) {
    var gradleArguments = new ArrayList<>(List.of(arguments));
    gradleArguments.add("--stacktrace");
    return GradleRunner.create()
        .withProjectDir(project.toFile())
        .withPluginClasspath()
        .withArguments(gradleArguments)
        .forwardOutput()
        .build();
  }

  private String jacksonTestOutput() throws IOException {
    return jacksonTestOutput("");
  }

  private String jacksonTestOutput(String dir) throws IOException {
    try (var files = Files.list(project.resolve(dir + "build/test-results/jacksonTest"))) {
      var output = new StringBuilder();
      for (var report : files.filter(f -> f.toString().endsWith(".xml")).toList()) {
        output.append(Files.readString(report));
      }
      return output.toString();
    }
  }

  private void write(String dependency, String jacksonPackage, String namesCall)
      throws IOException {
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
            implementation("%s")
            testImplementation(platform("org.junit:junit-bom:6.1.3"))
            testImplementation("org.junit.jupiter:junit-jupiter")
            testRuntimeOnly("org.junit.platform:junit-platform-launcher")
        }

        tasks.test { useJUnitPlatform() }
        """
            .formatted(dependency));
    sources("", jacksonPackage, namesCall);
  }

  private void sources(String dir, String jacksonPackage, String namesCall) throws IOException {
    if (jacksonPackage == null) {
      write(dir + "src/main/java/sample/Plain.java", "package sample;\n\npublic class Plain {}\n");
      return;
    }
    write(
        dir + "src/main/java/sample/Names.java",
        """
        package sample;

        import %1$s.databind.ObjectMapper;
        import java.util.ArrayList;
        import java.util.List;

        public class Names {
          public List<String> of(String json) throws Exception {
            var names = new ArrayList<String>();
            new ObjectMapper().readTree(json).%2$s;
            return names;
          }
        }
        """
            .formatted(jacksonPackage, namesCall));
    write(
        dir + "src/test/java/sample/NamesTest.java",
        """
        package sample;

        import static org.junit.jupiter.api.Assertions.assertEquals;

        import %s.databind.ObjectMapper;
        import java.util.List;
        import org.junit.jupiter.api.Test;

        class NamesTest {
          @Test
          void names() throws Exception {
            assertEquals(List.of("a", "b"), new Names().of("{\\"a\\":1,\\"b\\":2}"));
          }

          @Test
          void runtime() {
            System.out.println("mapper=" + new ObjectMapper().getClass().getPackageName());
          }
        }
        """
            .formatted(jacksonPackage));
  }

  private void write(String path, String content) throws IOException {
    var file = project.resolve(path);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }
}
