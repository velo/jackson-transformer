package com.marvinformatics.jackson.transformer;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

final class Fixtures {

  static final String PACKAGE = "com.marvinformatics.jackson.transformer.fixtures";
  static final String JACKSON3_PACKAGE = "com.marvinformatics.jackson.transformer.jackson3fixtures";

  private Fixtures() {}

  static List<Path> jackson3() {
    return Stream.of(
            "tools.jackson.databind.ObjectMapper",
            "tools.jackson.core.JsonParser",
            "tools.jackson.dataformat.yaml.YAMLFactory",
            "com.fasterxml.jackson.annotation.JsonIgnore")
        .map(Fixtures::jarOf)
        .toList();
  }

  static List<Path> jackson2() {
    return Stream.of(
            "com.fasterxml.jackson.databind.ObjectMapper",
            "com.fasterxml.jackson.core.JsonParser",
            "com.fasterxml.jackson.dataformat.yaml.YAMLFactory",
            "com.fasterxml.jackson.annotation.JsonIgnore")
        .map(Fixtures::jarOf)
        .toList();
  }

  static Path jarOf(String className) {
    try {
      var type = Class.forName(className);
      return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (ClassNotFoundException | URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  /// Copies the compiled Jackson 2 fixtures into a fresh class directory.
  static Path input(Path root) throws IOException {
    var target = copy(PACKAGE, root.resolve("in"));
    var services = target.resolve("META-INF/services/com.fasterxml.jackson.databind.Module");
    Files.createDirectories(services.getParent());
    Files.writeString(services, PACKAGE + ".ServiceModule\n");
    return target;
  }

  /// Copies the compiled Jackson 3 fixtures into a fresh class directory.
  static Path jackson3Input(Path root) throws IOException {
    return copy(JACKSON3_PACKAGE, root.resolve("in3"));
  }

  private static Path copy(String fixturePackage, Path target) throws IOException {
    var packagePath = fixturePackage.replace('.', '/');
    var source = jarOf(Fixtures.class.getName());
    try (var files = Files.walk(source.resolve(packagePath))) {
      for (var file : files.filter(Files::isRegularFile).toList()) {
        var copy = target.resolve(source.relativize(file).toString());
        Files.createDirectories(copy.getParent());
        Files.copy(file, copy);
      }
    }
    return target;
  }

  @SuppressWarnings("unchecked")
  static String run(Path classes, String fixture) throws Exception {
    try (var loader = new ChildFirstLoader(classes)) {
      var type = loader.loadClass(fixture.contains(".") ? fixture : PACKAGE + "." + fixture);
      return ((Supplier<String>) type.getDeclaredConstructor().newInstance()).get();
    }
  }

  /// Loads the fixture package from the transformed directory, everything else from the test
  /// classpath, which carries both Jackson majors.
  static final class ChildFirstLoader extends URLClassLoader {
    ChildFirstLoader(Path classes) throws MalformedURLException {
      super(new URL[] {classes.toUri().toURL()}, Fixtures.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (!name.startsWith(PACKAGE + ".") && !name.startsWith(JACKSON3_PACKAGE + ".")) {
        return super.loadClass(name, resolve);
      }
      synchronized (getClassLoadingLock(name)) {
        var loaded = findLoadedClass(name);
        if (loaded == null) {
          loaded = findClass(name);
        }
        if (resolve) {
          resolveClass(loaded);
        }
        return loaded;
      }
    }
  }
}
