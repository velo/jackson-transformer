package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;

import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClasspathSwapTest {

  private static final ClasspathEntry GUAVA =
      ClasspathEntry.of(new Coordinate("com.google", "guava", "33"), Path.of("g.jar"));
  private static final ClasspathEntry JACKSON2_DATABIND_ENTRY =
      ClasspathEntry.of(
          new Coordinate("com.fasterxml.jackson.core", "jackson-databind", "2.18"),
          Path.of("d2.jar"));
  private static final ClasspathEntry ANNOTATIONS =
      ClasspathEntry.of(
          new Coordinate("com.fasterxml.jackson.core", "jackson-annotations", "2.18"),
          Path.of("a.jar"));
  private static final List<ClasspathEntry> TARGET_JACKSON_ENTRIES =
      List.of(
          ClasspathEntry.of(
              new Coordinate("tools.jackson.core", "jackson-databind", "3.0.0"), Path.of("d3.jar")),
          ANNOTATIONS);

  private final ClasspathSwap underTest =
      new ClasspathSwap(
          Direction.TO_JACKSON_3, List.of(GUAVA, JACKSON2_DATABIND_ENTRY, ANNOTATIONS));

  @Test
  void given_jackson2Classpath_when_targetModules_then_targetDatabind() {
    assertThat(underTest.targetModules()).containsExactly("tools.jackson.core:jackson-databind");
  }

  @Test
  void given_jackson2Classpath_when_swapJacksonOnClasspath_then_sourceJacksonDropped() {
    assertThat(underTest.swapJacksonOnClasspath(TARGET_JACKSON_ENTRIES))
        .containsExactly(Path.of("d3.jar"), Path.of("a.jar"), Path.of("g.jar"));
  }

  @Test
  void given_jackson2Classpath_when_prependTargetJacksonToClasspath_then_sourceJacksonKept() {
    assertThat(underTest.prependTargetJacksonToClasspath(TARGET_JACKSON_ENTRIES))
        .containsExactly(Path.of("d3.jar"), Path.of("a.jar"), Path.of("g.jar"), Path.of("d2.jar"));
  }
}
