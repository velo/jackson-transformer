package com.marvinformatics.jackson.transformer.ant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.tools.ant.BuildException;
import org.apache.tools.ant.DefaultLogger;
import org.apache.tools.ant.Project;
import org.apache.tools.ant.ProjectHelper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AntTasksTest {

  @TempDir Path temp;

  @Test
  void given_ivyBuildOnJackson2_when_built_then_jackson3JarIsPublishedAndTestsPassOnJackson3()
      throws Exception {
    var sample =
        copy(
            Path.of(AntTasksTest.class.getResource("/ivy-sample").toURI()), temp.resolve("sample"));
    var out = new ByteArrayOutputStream();
    var project = project(sample, out);

    project.executeTarget("build");

    var log = out.toString(StandardCharsets.UTF_8);
    assertThat(sample.resolve("build/sample-1.0-jackson3.jar")).isRegularFile();
    assertThat(temp.resolve("published/com/example/sample/1.0/sample-1.0-jackson3.jar"))
        .isRegularFile();
    assertThat(log)
        .contains(
            "Detected target: jackson3",
            "Link check passed",
            "mapper=tools.jackson.databind",
            "Transformed tests run: 2, failures: 0");
  }

  @Test
  void given_classesWithoutJackson_when_transform_then_asksForExplicitTarget() throws Exception {
    var classes = temp.resolve("plain");
    var name = Plain.class.getName().replace('.', '/') + ".class";
    var source = Path.of(Plain.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    Files.createDirectories(classes.resolve(name).getParent());
    Files.copy(source.resolve(name), classes.resolve(name));
    var underTest = new TransformTask();
    underTest.setProject(new Project());
    underTest.setInput(classes.toFile());
    underTest.setOutput(temp.resolve("out").toFile());

    assertThatThrownBy(underTest::execute)
        .isInstanceOf(BuildException.class)
        .hasMessageContaining("neither Jackson 2 nor Jackson 3")
        .hasMessageContaining("Ant to=\"3\"");
  }

  private Project project(Path sample, ByteArrayOutputStream out) throws URISyntaxException {
    var project = new Project();
    var logger = new DefaultLogger();
    logger.setMessageOutputLevel(Project.MSG_INFO);
    logger.setOutputPrintStream(new PrintStream(out, true, StandardCharsets.UTF_8));
    logger.setErrorPrintStream(new PrintStream(out, true, StandardCharsets.UTF_8));
    project.addBuildListener(logger);
    project.init();
    project.setUserProperty("ivy.cache", temp.resolve("ivy-cache").toString());
    project.setUserProperty(
        "maven.repo.url", Path.of(System.getProperty("local.repo")).toUri().toString());
    project.setUserProperty("published.repo", temp.resolve("published").toString());
    for (var key :
        new String[] {
          "jackson2.version", "jackson3.version", "jackson-annotations.version", "junit.version"
        }) {
      project.setUserProperty(key, System.getProperty(key));
    }
    var buildFile = sample.resolve("build.xml").toFile();
    project.setUserProperty("ant.file", buildFile.getAbsolutePath());
    project.setBasedir(sample.toString());
    ProjectHelper.configureProject(project, buildFile);
    return project;
  }

  private static Path copy(Path from, Path to) throws IOException {
    try (var files = Files.walk(from)) {
      for (var file : files.toList()) {
        var target = to.resolve(from.relativize(file).toString());
        if (Files.isDirectory(file)) {
          Files.createDirectories(target);
        } else {
          Files.copy(file, target);
        }
      }
    }
    return to;
  }
}
