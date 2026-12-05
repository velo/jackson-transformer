package com.marvinformatics.jackson.transformer;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/// The forked `jackson-transformer-junit-runner` JVM that runs the transformed tests.
public record TestPlan(List<Path> classpath, String argLine, List<String> arguments) {

  public static final String MAIN_CLASS =
      "com.marvinformatics.jackson.transformer.junit.TransformedTestRunner";

  public TestPlan {
    classpath = List.copyOf(classpath);
    arguments = List.copyOf(arguments);
  }

  public List<String> command(Path argFile) {
    try {
      Files.write(argFile, List.of("-cp", quote(classpathString())), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    var command = new ArrayList<String>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    if (!argLine.isEmpty()) {
      command.addAll(List.of(argLine.split("\\s+")));
    }
    command.add("@" + argFile);
    command.add(MAIN_CLASS);
    command.addAll(arguments);
    return command;
  }

  private String classpathString() {
    return String.join(
        File.pathSeparator, classpath.stream().map(Path::toString).distinct().toList());
  }

  private static String quote(String value) {
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }
}
