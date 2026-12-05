package com.marvinformatics.jackson.transformer.acceptance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.marvinformatics.jackson.transformer.Direction;
import com.marvinformatics.jackson.transformer.JacksonTransformer;
import com.marvinformatics.jackson.transformer.LinkProblem;
import com.marvinformatics.jackson.transformer.LinkProblem.Kind;
import com.marvinformatics.jackson.transformer.fixture.ConfigNode;
import com.marvinformatics.jackson.transformer.fixture.Pipeline;
import java.io.File;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/// The fixture library is compiled against Jackson 2 only, like a third-party jar on a Jackson 3
/// stack.
class FixtureAcceptanceTest {

  private static final String PACKAGE = ConfigNode.class.getPackageName();
  private static final String JSON =
      """
      {
        "name": "ingest",
        "spec": {
          "parallelism": 2,
          "tags": ["nightly"],
          "configuration": {
            "slots": 2,
            "state": {"backend": {"type": "rocksdb"}},
            "hosts": ["a", "b"]
          }
        }
      }
      """;
  private static final String YAML =
      """
      name: ingest
      owner: ops
      spec:
        parallelism: 2
        tags: nightly
        memory: 2g
        configuration:
          slots: 2
          state:
            backend:
              type: rocksdb
          hosts: [a, b]
      """;
  private static final Map<String, String> FLAT =
      Map.of("slots", "2", "state.backend.type", "rocksdb", "hosts", "a;b");
  private static final String CONFIGURATION = "{hosts=a;b, slots=2, state.backend.type=rocksdb}";

  @TempDir Path temp;

  @Test
  void given_originalFixture_when_readWithJackson2_then_configurationIsFlattened()
      throws Exception {
    var underTest = new ObjectMapper();

    var pipeline = underTest.readValue(JSON, Pipeline.class);

    assertThat(pipeline.getSpec().getConfiguration().asFlatMap())
        .containsExactlyInAnyOrderEntriesOf(FLAT);
  }

  @Test
  void given_originalFixture_when_readWithJackson3_then_configurationIsEmpty() {
    var underTest = lenientJackson3();

    var pipeline = underTest.readValue(JSON, Pipeline.class);

    assertThat(pipeline.getSpec().getParallelism()).isEqualTo(2);
    assertThat(pipeline.getSpec().getConfiguration().asFlatMap()).isEmpty();
  }

  @Test
  void given_transformedFixture_when_readWithJackson3_then_configurationRoundTrips()
      throws Exception {
    var underTest = lenientJackson3();

    try (var loader = new ChildFirstLoader(transform())) {
      var type = loader.loadClass(PACKAGE + ".Pipeline");
      var pipeline = underTest.readValue(JSON, type);
      var reread = underTest.readValue(underTest.writeValueAsString(pipeline), type);

      assertThat(flatConfiguration(pipeline)).containsExactlyInAnyOrderEntriesOf(FLAT);
      assertThat(flatConfiguration(reread)).containsExactlyInAnyOrderEntriesOf(FLAT);
    }
  }

  @Test
  void given_transformedFixture_when_readThroughMutatedYamlMapper_then_behavesLikeJackson2()
      throws Exception {
    var original = new Fixture(getClass().getClassLoader());

    try (var loader = new ChildFirstLoader(transform())) {
      var underTest = new Fixture(loader);

      assertThat(underTest.call("PipelineYaml", "read", YAML))
          .isEqualTo(original.call("PipelineYaml", "read", YAML))
          .isEqualTo(underTest.yamlRoundTrip(YAML))
          .isEqualTo(
              "ingest: parallelism=2, tags=[nightly], memory=2048m, configuration="
                  + CONFIGURATION);
    }
  }

  @Test
  void given_transformedFixture_when_readFromUrl_then_behavesLikeJackson2() throws Exception {
    var catalog =
        write("catalog.json", "{\"pipelines\": [{\"name\": \"ingest\"}, {\"name\": \"export\"}]}");
    var pipeline = write("pipeline.json", JSON);
    var yaml = write("pipeline.yaml", YAML);
    var original = new Fixture(getClass().getClassLoader());

    try (var loader = new ChildFirstLoader(transform())) {
      var underTest = new Fixture(loader);

      assertThat(underTest.call("PipelineCatalog", "names", catalog))
          .isEqualTo(original.call("PipelineCatalog", "names", catalog))
          .isEqualTo("[ingest, export]");
      assertThat(underTest.call("PipelineCatalog", "load", pipeline))
          .isEqualTo(original.call("PipelineCatalog", "load", pipeline))
          .isEqualTo(
              "ingest: parallelism=2, tags=[nightly], memory=null, configuration=" + CONFIGURATION);
      assertThat(underTest.call("PipelineYaml", "read", yaml))
          .isEqualTo(original.call("PipelineYaml", "read", yaml))
          .isEqualTo(
              "ingest: parallelism=2, tags=[nightly], memory=2048m, configuration="
                  + CONFIGURATION);
    }
  }

  @Test
  void given_fixture_when_transformed_then_onlyTheVisibilityChangeFailsTheLinkCheck() {
    var underTest = transformer(List.of());

    var result = underTest.transform(fixture(), output());

    assertThat(result.report().errors())
        .extracting(LinkProblem::className, LinkProblem::kind, LinkProblem::reference)
        .containsExactly(
            tuple(
                PACKAGE.replace('.', '/') + "/FieldVisibility",
                Kind.MISSING_METHOD,
                "tools.jackson.databind.ObjectMapper.setVisibility(Lcom/fasterxml/jackson/annotation/PropertyAccessor;Lcom/fasterxml/jackson/annotation/JsonAutoDetect$Visibility;)Ltools/jackson/databind/ObjectMapper;"));
  }

  @Test
  void given_visibilityChangeExcluded_when_transformed_then_everyOtherReferenceLinks() {
    var underTest = transformer(List.of("**.FieldVisibility"));

    var result = underTest.transform(fixture(), output());

    assertThat(result.report().errors()).as(result.report().format()).isEmpty();
    assertThat(result.report().warnings())
        .extracting(LinkProblem::className)
        .containsOnly(PACKAGE.replace('.', '/') + "/FieldVisibility");
  }

  private static JsonMapper lenientJackson3() {
    return JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
  }

  @SuppressWarnings("unchecked")
  private static Map<String, String> flatConfiguration(Object pipeline) throws Exception {
    var spec = pipeline.getClass().getMethod("getSpec").invoke(pipeline);
    var configuration = spec.getClass().getMethod("getConfiguration").invoke(spec);
    return (Map<String, String>)
        configuration.getClass().getMethod("asFlatMap").invoke(configuration);
  }

  private URL write(String name, String content) throws Exception {
    return Files.writeString(temp.resolve(name), content).toUri().toURL();
  }

  private Path transform() {
    var output = output();
    var result = transformer(List.of("**.FieldVisibility")).transform(fixture(), output);
    assertThat(result.report().hasErrors()).as(result.report().format()).isFalse();
    return output;
  }

  private Path output() {
    return temp.resolve(Files.isDirectory(fixture()) ? "fixture-jackson3" : "fixture-jackson3.jar");
  }

  private static JacksonTransformer transformer(List<String> excludes) {
    var classpath =
        Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
            .map(Path::of)
            .filter(entry -> !entry.equals(fixture()))
            .toList();
    return JacksonTransformer.builder(Direction.TO_JACKSON_3)
        .classpath(classpath)
        .excludes(excludes)
        .build();
  }

  private static Path fixture() {
    try {
      return Path.of(ConfigNode.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  /// Calls the fixture's public API by name, so the same call runs on either Jackson.
  private record Fixture(ClassLoader loader) {

    String call(String type, String method, Object argument) throws Exception {
      return String.valueOf(invoke(type, method, argument));
    }

    String yamlRoundTrip(String yaml) throws Exception {
      var reader = loader.loadClass(PACKAGE + ".PipelineYaml").getConstructor().newInstance();
      var pipeline = reader.getClass().getMethod("read", String.class).invoke(reader, yaml);
      var written =
          reader.getClass().getMethod("write", pipeline.getClass()).invoke(reader, pipeline);
      return String.valueOf(
          reader.getClass().getMethod("read", String.class).invoke(reader, written));
    }

    private Object invoke(String type, String method, Object argument) throws Exception {
      var target = loader.loadClass(PACKAGE + "." + type).getConstructor().newInstance();
      return target.getClass().getMethod(method, argument.getClass()).invoke(target, argument);
    }
  }

  /// Loads the fixture package from the transformed output and everything else from the test
  /// classpath.
  private static final class ChildFirstLoader extends URLClassLoader {
    ChildFirstLoader(Path transformed) throws MalformedURLException {
      super(new URL[] {transformed.toUri().toURL()}, ChildFirstLoader.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (!name.startsWith(PACKAGE + ".")) {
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
