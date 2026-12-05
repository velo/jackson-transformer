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

    assertThat(pipeline.getSpec().getConfiguration().flattenToDottedKeys())
        .containsExactlyInAnyOrderEntriesOf(FLAT);
  }

  @Test
  void given_originalFixture_when_readWithJackson3_then_configurationIsEmpty() {
    var underTest = createJackson3MapperIgnoringUnknownProperties();

    var pipeline = underTest.readValue(JSON, Pipeline.class);

    assertThat(pipeline.getSpec().getParallelism()).isEqualTo(2);
    assertThat(pipeline.getSpec().getConfiguration().flattenToDottedKeys()).isEmpty();
  }

  @Test
  void given_transformedFixture_when_readWithJackson3_then_configurationRoundTrips()
      throws Exception {
    var underTest = createJackson3MapperIgnoringUnknownProperties();

    try (var loader = new ChildFirstLoader(transformFixtureExcludingFieldVisibility())) {
      var type = loader.loadClass(PACKAGE + ".Pipeline");
      var pipeline = underTest.readValue(JSON, type);
      var reread = underTest.readValue(underTest.writeValueAsString(pipeline), type);

      assertThat(readFlatConfigurationReflectively(pipeline))
          .containsExactlyInAnyOrderEntriesOf(FLAT);
      assertThat(readFlatConfigurationReflectively(reread))
          .containsExactlyInAnyOrderEntriesOf(FLAT);
    }
  }

  @Test
  void given_transformedFixture_when_readThroughMutatedYamlMapper_then_behavesLikeJackson2()
      throws Exception {
    var original = new Fixture(getClass().getClassLoader());

    try (var loader = new ChildFirstLoader(transformFixtureExcludingFieldVisibility())) {
      var underTest = new Fixture(loader);

      assertThat(underTest.invokeToString("PipelineYaml", "read", YAML))
          .isEqualTo(original.invokeToString("PipelineYaml", "read", YAML))
          .isEqualTo(underTest.describePipelineAfterYamlRoundTrip(YAML))
          .isEqualTo(
              "ingest: parallelism=2, tags=[nightly], memory=2048m, configuration="
                  + CONFIGURATION);
    }
  }

  @Test
  void given_transformedFixture_when_readFromUrl_then_behavesLikeJackson2() throws Exception {
    var catalogUrl =
        writeTempFileAndGetUrl(
            "catalog.json", "{\"pipelines\": [{\"name\": \"ingest\"}, {\"name\": \"export\"}]}");
    var pipelineJsonUrl = writeTempFileAndGetUrl("pipeline.json", JSON);
    var pipelineYamlUrl = writeTempFileAndGetUrl("pipeline.yaml", YAML);
    var original = new Fixture(getClass().getClassLoader());

    try (var loader = new ChildFirstLoader(transformFixtureExcludingFieldVisibility())) {
      var underTest = new Fixture(loader);

      assertThat(underTest.invokeToString("PipelineCatalog", "readPipelineNames", catalogUrl))
          .isEqualTo(original.invokeToString("PipelineCatalog", "readPipelineNames", catalogUrl))
          .isEqualTo("[ingest, export]");
      assertThat(underTest.invokeToString("PipelineCatalog", "readPipeline", pipelineJsonUrl))
          .isEqualTo(original.invokeToString("PipelineCatalog", "readPipeline", pipelineJsonUrl))
          .isEqualTo(
              "ingest: parallelism=2, tags=[nightly], memory=null, configuration=" + CONFIGURATION);
      assertThat(underTest.invokeToString("PipelineYaml", "read", pipelineYamlUrl))
          .isEqualTo(original.invokeToString("PipelineYaml", "read", pipelineYamlUrl))
          .isEqualTo(
              "ingest: parallelism=2, tags=[nightly], memory=2048m, configuration="
                  + CONFIGURATION);
    }
  }

  @Test
  void given_fixture_when_transformed_then_onlyTheVisibilityChangeFailsTheLinkCheck() {
    var underTest = buildTransformerExcluding(List.of());

    var unexcludedTransformation =
        underTest.transform(locateFixtureLibrary(), resolveTransformedFixturePath());

    assertThat(unexcludedTransformation.report().errors())
        .extracting(LinkProblem::className, LinkProblem::kind, LinkProblem::reference)
        .containsExactly(
            tuple(
                PACKAGE.replace('.', '/') + "/FieldVisibility",
                Kind.MISSING_METHOD,
                "tools.jackson.databind.ObjectMapper.setVisibility(Lcom/fasterxml/jackson/annotation/PropertyAccessor;Lcom/fasterxml/jackson/annotation/JsonAutoDetect$Visibility;)Ltools/jackson/databind/ObjectMapper;"));
  }

  @Test
  void given_visibilityChangeExcluded_when_transformed_then_everyOtherReferenceLinks() {
    var underTest = buildTransformerExcluding(List.of("**.FieldVisibility"));

    var result = underTest.transform(locateFixtureLibrary(), resolveTransformedFixturePath());

    assertThat(result.report().errors()).as(result.report().format()).isEmpty();
    assertThat(result.report().warnings())
        .extracting(LinkProblem::className)
        .containsOnly(PACKAGE.replace('.', '/') + "/FieldVisibility");
  }

  private static JsonMapper createJackson3MapperIgnoringUnknownProperties() {
    return JsonMapper.builder().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build();
  }

  @SuppressWarnings("unchecked")
  private static Map<String, String> readFlatConfigurationReflectively(Object pipeline)
      throws Exception {
    var spec = invokeMethod(pipeline, "getSpec");
    var configuration = invokeMethod(spec, "getConfiguration");
    return (Map<String, String>) invokeMethod(configuration, "flattenToDottedKeys");
  }

  private static Object invokeMethod(Object target, String methodName, Object... arguments)
      throws Exception {
    var parameterTypes = Arrays.stream(arguments).map(Object::getClass).toArray(Class<?>[]::new);
    return target.getClass().getMethod(methodName, parameterTypes).invoke(target, arguments);
  }

  private URL writeTempFileAndGetUrl(String fileName, String content) throws Exception {
    return Files.writeString(temp.resolve(fileName), content).toUri().toURL();
  }

  private Path transformFixtureExcludingFieldVisibility() {
    var transformedFixturePath = resolveTransformedFixturePath();
    var result =
        buildTransformerExcluding(List.of("**.FieldVisibility"))
            .transform(locateFixtureLibrary(), transformedFixturePath);
    assertThat(result.report().hasErrors()).as(result.report().format()).isFalse();
    return transformedFixturePath;
  }

  private Path resolveTransformedFixturePath() {
    return temp.resolve(
        Files.isDirectory(locateFixtureLibrary()) ? "fixture-jackson3" : "fixture-jackson3.jar");
  }

  private static JacksonTransformer buildTransformerExcluding(List<String> excludes) {
    var classpath =
        Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
            .map(Path::of)
            .filter(entry -> !entry.equals(locateFixtureLibrary()))
            .toList();
    return JacksonTransformer.builder(Direction.TO_JACKSON_3)
        .classpath(classpath)
        .excludes(excludes)
        .build();
  }

  private static Path locateFixtureLibrary() {
    try {
      return Path.of(ConfigNode.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  /// Calls the fixture's public API by name, so the same call runs on either Jackson.
  private record Fixture(ClassLoader loader) {

    String invokeToString(String className, String methodName, Object argument) throws Exception {
      return String.valueOf(invokeOnNewFixtureInstance(className, methodName, argument));
    }

    String describePipelineAfterYamlRoundTrip(String pipelineYaml) throws Exception {
      var reader = newFixtureInstance("PipelineYaml");
      var pipeline = invokeMethod(reader, "read", pipelineYaml);
      var writtenYaml = invokeMethod(reader, "serializeToYaml", pipeline);
      return String.valueOf(invokeMethod(reader, "read", writtenYaml));
    }

    private Object invokeOnNewFixtureInstance(String className, String methodName, Object argument)
        throws Exception {
      return invokeMethod(newFixtureInstance(className), methodName, argument);
    }

    private Object newFixtureInstance(String className) throws Exception {
      return loader.loadClass(PACKAGE + "." + className).getConstructor().newInstance();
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
