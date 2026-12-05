package com.marvinformatics.jackson.transformer;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/// The forked `jackson-transformer-junit-runner` JVM that runs the transformed tests.
public record TestPlan(List<Path> classpath, String argLine, List<String> runnerArguments) {

  public static final String MAIN_CLASS =
      "com.marvinformatics.jackson.transformer.junit.TransformedTestRunner";

  public TestPlan {
    classpath = List.copyOf(classpath);
    runnerArguments = List.copyOf(runnerArguments);
  }

  public List<String> writeClasspathArgFileAndBuildJavaCommand(Path classpathArgFile) {
    try {
      Files.write(classpathArgFile, List.of("-cp", quote(joinDistinctClasspathEntries())));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    var javaCommand = new ArrayList<String>();
    javaCommand.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    if (!argLine.isEmpty()) {
      javaCommand.addAll(List.of(argLine.split("\\s+")));
    }
    javaCommand.add("@" + classpathArgFile);
    javaCommand.add(MAIN_CLASS);
    javaCommand.addAll(runnerArguments);
    return javaCommand;
  }

  private String joinDistinctClasspathEntries() {
    return String.join(
        File.pathSeparator, classpath.stream().map(Path::toString).distinct().toList());
  }

  private static String quote(String value) {
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }
}
