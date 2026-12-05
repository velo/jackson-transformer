package com.marvinformatics.jackson.transformer.cli;

import com.marvinformatics.jackson.transformer.BuildContext;
import com.marvinformatics.jackson.transformer.BuildLog.Level;
import com.marvinformatics.jackson.transformer.BuildToolFacade;
import com.marvinformatics.jackson.transformer.Direction;
import com.marvinformatics.jackson.transformer.TargetedTransformation;
import com.marvinformatics.jackson.transformer.TransformSettings;
import com.marvinformatics.jackson.transformer.TransformationFailedException;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/// Command line entry point.
@Command(
    name = "jackson-transformer",
    mixinStandardHelpOptions = true,
    versionProvider = Main.Version.class,
    description = "Transforms a jar or class directory between Jackson 2 and Jackson 3.")
public final class Main implements Callable<Integer> {

  static final List<String> BUNDLED =
      List.of("jackson-databind.jar", "jackson-core.jar", "jackson-annotations.jar");

  @Spec CommandLine.Model.CommandSpec spec;

  @Parameters(index = "0", description = "Input jar or class directory.")
  Path input;

  @Parameters(index = "1", description = "Output jar or class directory.")
  Path output;

  @Option(
      names = "--to",
      description = "Target Jackson major version, 3 or 2; detected from the input when omitted.")
  String to;

  @Option(
      names = {"--classpath", "-cp"},
      split = "${sys:path.separator}",
      description =
          "Jars the link check resolves against; defaults to the bundled target Jackson jars.")
  List<Path> classpath = new ArrayList<>();

  @Option(
      names = "--exclude",
      description =
          "Class name glob whose link errors only warn, e.g. '**.CrdCompatibilityChecker'.")
  List<String> excludes = new ArrayList<>();

  @Option(
      names = "--jackson2-defaults",
      description =
          "Rewrite new ObjectMapper() to JsonMapper.builderWithJackson2Defaults().build().")
  boolean jackson2Defaults;

  @Option(names = "--no-fail", description = "Write the output even when the link check fails.")
  boolean noFail;

  public static void main(String[] args) {
    System.exit(new CommandLine(new Main()).execute(args));
  }

  @Override
  public Integer call() throws IOException {
    var out = spec.commandLine().getOut();
    var settings =
        TransformSettings.builder()
            .targetJackson(to)
            .excludes(excludes)
            .jackson2Defaults(jackson2Defaults)
            .failOnLinkError(!noFail)
            .build();
    var buildContext =
        BuildContext.of("--no-fail", (level, message) -> out.println(toLinePrefix(level) + message))
            .withDetectionClasses(input);
    var err = spec.commandLine().getErr();
    TargetedTransformation transformation;
    try {
      transformation =
          new BuildToolFacade(settings, buildContext).resolveTransformTarget().orElseThrow();
    } catch (TransformationFailedException e) {
      err.println(e.getMessage());
      return 2;
    }
    var direction = transformation.target().direction();
    var linkClasspath = classpath.isEmpty() ? bundled(direction) : classpath;
    try {
      transformation.transform(input, output, linkClasspath);
    } catch (TransformationFailedException e) {
      out.flush();
      err.println(e.getMessage());
      deleteOutput();
      return 1;
    }
    out.flush();
    return 0;
  }

  private static String toLinePrefix(Level level) {
    return level == Level.WARN ? "NOTE " : "";
  }

  private void deleteOutput() throws IOException {
    if (Files.isRegularFile(output)) {
      Files.delete(output);
    }
  }

  static List<Path> bundled(Direction direction) {
    try {
      var directory = Files.createTempDirectory("jackson-transformer");
      directory.toFile().deleteOnExit();
      var folder = direction == Direction.TO_JACKSON_3 ? "jackson3" : "jackson2";
      var jars = new ArrayList<Path>();
      for (var name : BUNDLED) {
        var resource = "/META-INF/jackson-transformer/" + folder + "/" + name;
        try (var in = Main.class.getResourceAsStream(resource)) {
          if (in == null) {
            throw new IllegalStateException("Missing bundled " + resource);
          }
          var jar = directory.resolve(name);
          Files.copy(in, jar, StandardCopyOption.REPLACE_EXISTING);
          jar.toFile().deleteOnExit();
          jars.add(jar);
        }
      }
      return jars;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static int run(PrintWriter out, String... args) {
    var commandLine = new CommandLine(new Main());
    commandLine.setOut(out);
    commandLine.setErr(out);
    return commandLine.execute(args);
  }

  static final class Version implements CommandLine.IVersionProvider {
    @Override
    public String[] getVersion() {
      var version = Main.class.getPackage().getImplementationVersion();
      return new String[] {"jackson-transformer " + (version == null ? "dev" : version)};
    }
  }
}
