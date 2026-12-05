package com.marvinformatics.jackson.transformer.cli;

import static org.assertj.core.api.Assertions.assertThat;

import com.marvinformatics.jackson.transformer.cli.sample.Names;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

  @TempDir Path temp;

  private final StringWriter console = new StringWriter();

  @Test
  void given_linkableJar_when_transformedTo3_then_outputJarIsWritten() throws Exception {
    var in = jar("Names");
    var out = temp.resolve("names-jackson3.jar");

    var exitCode = Main.run(new PrintWriter(console), in.toString(), out.toString(), "--to", "3");

    assertThat(exitCode).as(console.toString()).isZero();
    assertThat(console.toString()).contains("Link check passed");
    try (var zip = new ZipFile(out.toFile())) {
      assertThat(zip.getEntry(Names.class.getName().replace('.', '/') + ".class")).isNotNull();
    }
  }

  @Test
  void given_unlinkableCall_when_transformedTo3_then_failsAndRemovesOutput() throws Exception {
    var in = jar("Remote");
    var out = temp.resolve("remote-jackson3.jar");

    var exitCode = Main.run(new PrintWriter(console), in.toString(), out.toString(), "--to", "3");

    assertThat(exitCode).isEqualTo(1);
    assertThat(console.toString())
        .contains("method not found: tools.jackson.databind.ObjectMapper.readTree(Ljava/net/URL;)");
    assertThat(out).doesNotExist();
  }

  @Test
  void given_excludedClass_when_transformedTo3_then_succeedsWithWarning() throws Exception {
    var in = jar("Remote");
    var out = temp.resolve("remote-jackson3.jar");

    var exitCode =
        Main.run(
            new PrintWriter(console),
            in.toString(),
            out.toString(),
            "--to",
            "3",
            "--exclude",
            "**.Remote");

    assertThat(exitCode).isZero();
    assertThat(console.toString()).contains("WARNING");
    assertThat(out).exists();
  }

  private Path jar(String simpleName) throws IOException, URISyntaxException {
    var classes = Path.of(Names.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    var entry = Names.class.getPackageName().replace('.', '/') + "/" + simpleName + ".class";
    var jar = temp.resolve(simpleName + ".jar");
    try (var zip = new ZipOutputStream(Files.newOutputStream(jar))) {
      zip.putNextEntry(new ZipEntry(entry));
      Files.copy(classes.resolve(entry), zip);
      zip.closeEntry();
    }
    return jar;
  }
}
