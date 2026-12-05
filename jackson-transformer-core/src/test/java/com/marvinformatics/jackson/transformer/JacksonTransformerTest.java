package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.marvinformatics.jackson.transformer.LinkProblem.Kind;
import com.marvinformatics.jackson.transformer.LinkProblem.Severity;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

class JacksonTransformerTest {

  private static final String UNSUPPORTED =
      Fixtures.PACKAGE.replace('.', '/') + "/UnsupportedFixture";
  private static final String ENABLE =
      "tools.jackson.databind.ObjectMapper.enable(Ltools/jackson/databind/SerializationFeature;)Ltools/jackson/databind/ObjectMapper;";

  @TempDir Path temp;

  private Path input;
  private Path output;

  @BeforeEach
  void setUp() throws Exception {
    input = Fixtures.input(temp);
    output = temp.resolve("out");
  }

  @Test
  void given_jackson2Classes_when_transformedTo3_then_onlyUnreassignableMappersFailTheLinkCheck() {
    var underTest = transformer(List.of());

    var result = underTest.transform(input, output);

    assertThat(result.classes()).isEqualTo(21);
    assertThat(result.report().errors())
        .extracting(LinkProblem::className, LinkProblem::kind, LinkProblem::reference)
        .containsExactlyInAnyOrder(
            tuple(UNSUPPORTED, Kind.MISSING_METHOD, ENABLE),
            tuple(UNSUPPORTED, Kind.MISSING_METHOD, ENABLE),
            tuple(UNSUPPORTED, Kind.MISSING_METHOD, ENABLE),
            tuple(
                UNSUPPORTED,
                Kind.MISSING_METHOD,
                "tools.jackson.databind.ObjectMapper.disable(Ltools/jackson/databind/SerializationFeature;)Ltools/jackson/databind/ObjectMapper;"));
    assertThat(result.notes())
        .contains(
            unreassignable("enableIndentOutput", "enable"),
            unreassignable("enableThenDisable", "enable"),
            unreassignable("enableThenDisable", "disable"),
            unreassignable("assignAndEnable", "enable"))
        .noneMatch(note -> note.contains("returned by a method"));
  }

  @Test
  void given_classCompiledForJava7_when_transformed_then_callSitesAreLeftForTheLinkCheck()
      throws Exception {
    var urlFixture = input.resolve(Fixtures.PACKAGE.replace('.', '/') + "/UrlFixture.class");
    var writer = new ClassWriter(0);
    new ClassReader(Files.readAllBytes(urlFixture))
        .accept(
            new ClassVisitor(Opcodes.ASM9, writer) {
              @Override
              public void visit(
                  int version,
                  int access,
                  String name,
                  String signature,
                  String superName,
                  String[] interfaces) {
                super.visit(Opcodes.V1_7, access, name, signature, superName, interfaces);
              }
            },
            0);
    Files.write(urlFixture, writer.toByteArray());

    var result = transformer(List.of()).transform(input, output);

    assertThat(result.report().errors())
        .extracting(LinkProblem::className)
        .contains(Fixtures.PACKAGE.replace('.', '/') + "/UrlFixture");
    assertThat(result.notes())
        .contains(
            Fixtures.PACKAGE
                + ".UrlFixture is compiled for Java 7; call sites are only rewritten in Java 8 or"
                + " newer class files");
  }

  @Test
  void given_interfaceDefaultMethods_when_runOnJackson3_then_helpersAreAddedToTheInterface()
      throws Exception {
    transformer(List.of()).transform(input, output);

    assertThat(Fixtures.run(output, "DefaultMethodFixture"))
        .isEqualTo(Fixtures.run(input, "DefaultMethodFixture"))
        .isEqualTo("from-url|{\"camelName\":\"v\"}|{\"Labelled\":{\"label\":\"l\"}}");
  }

  @Test
  void given_urlReadingCode_when_runOnJackson3_then_resultsMatchJackson2() throws Exception {
    transformer(List.of()).transform(input, output);

    assertThat(Fixtures.run(output, "UrlFixture"))
        .isEqualTo(Fixtures.run(input, "UrlFixture"))
        .isEqualTo("from-url,2,2,{name=from-url, count=2}");
  }

  @Test
  void given_mapperMutators_when_runOnJackson3_then_rebuiltMappersAreStoredBack() throws Exception {
    var result = transformer(List.of()).transform(input, output);

    assertThat(result.notes())
        .contains(
            Fixtures.PACKAGE
                + ".MutatorFixture.get reassigns the rebuilt mapper, so field finalMapper is no"
                + " longer final");

    assertThat(Fixtures.run(output, "MutatorFixture"))
        .isEqualTo(Fixtures.run(input, "MutatorFixture"))
        .isEqualTo(
            """
            {"camelName":"v"}|"custom:l"|{"camel_name":"v","missing":null}\
            |{"Item":{"camelName":"v","missing":null}}|{}\
            |{"Labelled":{"label":"l"}}|false""");
  }

  @Test
  void given_excludedClass_when_transformed_then_itsLinkErrorsAreWarnings() {
    var underTest = transformer(List.of("**.UnsupportedFixture"));

    var result = underTest.transform(input, output);

    assertThat(result.report().hasErrors()).isFalse();
    assertThat(result.report().warnings())
        .extracting(LinkProblem::severity, LinkProblem::kind)
        .containsExactly(
            tuple(Severity.WARNING, Kind.MISSING_METHOD),
            tuple(Severity.WARNING, Kind.MISSING_METHOD),
            tuple(Severity.WARNING, Kind.MISSING_METHOD),
            tuple(Severity.WARNING, Kind.MISSING_METHOD));
  }

  @Test
  void given_treeApiCalls_when_runOnJackson3_then_iteratorsAndRenamesWork() throws Exception {
    transformer(List.of()).transform(input, output);

    assertThat(Fixtures.run(output, "TreeFixture"))
        .isEqualTo("a=true,b=false,a,b,x,y,null,{\"c\":\"1\",\"d\":\"z\"}");
  }

  @Test
  void given_customObjectNodeWithJackson2Deserializer_when_runOnJackson3_then_configIsRead()
      throws Exception {
    transformer(List.of()).transform(input, output);

    assertThat(Fixtures.run(output, "CustomNodeFixture")).isEqualTo("{a.b=c, d=1}");
  }

  @Test
  void given_voidGeneratorCalls_when_runOnJackson3_then_fluentResultsArePopped() throws Exception {
    transformer(List.of()).transform(input, output);

    assertThat(Fixtures.run(output, "SerializerFixture"))
        .isEqualTo("{\"label\":\"p\",\"x\":3,\"tags\":[\"t\"]}");
  }

  @Test
  void given_catchOfJsonProcessingException_when_runOnJackson3_then_jacksonExceptionIsCaught()
      throws Exception {
    transformer(List.of()).transform(input, output);

    assertThat(Fixtures.run(output, "ExceptionFixture")).startsWith("caught ");
  }

  @Test
  void given_jackson2Defaults_when_newObjectMapper_then_propertyOrderIsKept() throws Exception {
    var underTest =
        JacksonTransformer.builder(Direction.TO_JACKSON_3)
            .classpath(Fixtures.jackson3())
            .jackson2Defaults(true)
            .build();

    var result = underTest.transform(input, output);

    assertThat(result.notes()).noneMatch(note -> note.contains("new ObjectMapper()"));
    assertThat(Fixtures.run(output, "DefaultsFixture"))
        .isEqualTo("{\"zeta\":\"z\",\"alpha\":\"a\"}");
  }

  @Test
  void given_plainNewObjectMapper_when_transformed_then_defaultsChangeIsNoted() {
    var result = transformer(List.of()).transform(input, output);

    assertThat(result.notes())
        .anySatisfy(n -> assertThat(n).contains("DefaultsFixture.get creates new ObjectMapper()"));
  }

  @Test
  void given_serviceFile_when_transformed_then_itIsRenamed() throws Exception {
    transformer(List.of()).transform(input, output);

    assertThat(output.resolve("META-INF/services/tools.jackson.databind.JacksonModule"))
        .hasContent(Fixtures.PACKAGE + ".ServiceModule");
    assertThat(output.resolve("META-INF/services/com.fasterxml.jackson.databind.Module"))
        .doesNotExist();
  }

  @Test
  void given_jar_when_transformed_then_jarIsWritten() throws Exception {
    var jar = temp.resolve("in.jar");
    JarSupport.zip(input, jar);
    var target = temp.resolve("out.jar");

    var result = transformer(List.of("**.UnsupportedFixture")).transform(jar, target);

    assertThat(result.report().hasErrors()).isFalse();
    assertThat(Files.size(target)).isPositive();
  }

  @Test
  void given_jackson3Output_when_transformedBackTo2_then_treeFixtureStillRuns() throws Exception {
    transformer(List.of()).transform(input, output);
    var back = temp.resolve("back");
    var underTest =
        JacksonTransformer.builder(Direction.TO_JACKSON_2)
            .classpath(Fixtures.jackson2())
            .excludes(List.of("**.MutatorFixture", "**.UnsupportedFixture", "**.MapperReader"))
            .build();

    var result = underTest.transform(output, back);

    assertThat(result.report().errors()).isEmpty();
    assertThat(Fixtures.run(back, "TreeFixture"))
        .isEqualTo("a=true,b=false,a,b,x,y,null,{\"c\":\"1\",\"d\":\"z\"}");
  }

  @Test
  void given_slashSeparatedGlob_when_matched_then_coversThePackagesAndNestedClasses() {
    var underTest = JacksonTransformer.glob("com/example/**/LegacyChecker*");

    assertThat(underTest.matcher("com.example.api.validation.LegacyChecker").matches()).isTrue();
    assertThat(underTest.matcher("com.example.api.LegacyChecker$1").matches()).isTrue();
    assertThat(underTest.matcher("com.example.api.Other").matches()).isFalse();
  }

  private static String unreassignable(String method, String mutator) {
    return Fixtures.PACKAGE
        + ".UnsupportedFixture."
        + method
        + " calls "
        + mutator
        + " on a mapper it cannot reassign; Jackson 3 mappers are immutable";
  }

  private static JacksonTransformer transformer(List<String> excludes) {
    return JacksonTransformer.builder(Direction.TO_JACKSON_3)
        .classpath(Fixtures.jackson3())
        .excludes(excludes)
        .build();
  }

  @Test
  void given_jackson3CollectionsUsedAsCollections_when_transformedTo2_then_iteratorsAreCollected()
      throws Exception {
    var input = Fixtures.jackson3Input(temp);
    var fixture = Fixtures.JACKSON3_PACKAGE + ".CollectionsFixture";
    var expected = Fixtures.run(input, fixture);
    var output = temp.resolve("out2");
    var underTest =
        JacksonTransformer.builder(Direction.TO_JACKSON_2).classpath(Fixtures.jackson2()).build();

    var result = underTest.transform(input, output);

    assertThat(result.report().errors()).as(result.summary()).isEmpty();
    assertThat(expected).isEqualTo("a,b,2,a,b,x,y,false,true");
    assertThat(Fixtures.run(output, fixture)).isEqualTo(expected);
    var transformed =
        Files.readString(
            output.resolve(fixture.replace('.', '/') + ".class"), StandardCharsets.ISO_8859_1);
    assertThat(transformed)
        .contains("jackson$toList", "fieldNames")
        .doesNotContain("tools/jackson");
  }

  @Test
  void given_jackson3CollectionsInDefaultMethod_when_transformedTo2_then_interfaceHostsTheHelper()
      throws Exception {
    var input = Fixtures.jackson3Input(temp);
    var fixture = Fixtures.JACKSON3_PACKAGE + ".DefaultMethodCollectionsFixture";
    var output = temp.resolve("out2");
    var underTest =
        JacksonTransformer.builder(Direction.TO_JACKSON_2).classpath(Fixtures.jackson2()).build();

    var result = underTest.transform(input, output);

    assertThat(result.report().errors()).as(result.summary()).isEmpty();
    assertThat(Fixtures.run(output, fixture))
        .isEqualTo(Fixtures.run(input, fixture))
        .isEqualTo("a,b,2");
  }
}
