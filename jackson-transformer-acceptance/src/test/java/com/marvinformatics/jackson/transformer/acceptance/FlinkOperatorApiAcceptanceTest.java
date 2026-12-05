package com.marvinformatics.jackson.transformer.acceptance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.marvinformatics.jackson.transformer.Direction;
import com.marvinformatics.jackson.transformer.JacksonTransformer;
import com.marvinformatics.jackson.transformer.LinkProblem;
import io.fabric8.kubernetes.client.utils.KubernetesSerialization;
import java.io.File;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/// `flink-kubernetes-operator-api` 1.16.1 is compiled against Jackson 2; fabric8 8 runs Jackson 3.
class FlinkOperatorApiAcceptanceTest {

  private static final String API_PACKAGE = "org.apache.flink.kubernetes.operator.api.";
  private static final String FLINK_DEPLOYMENT = API_PACKAGE + "FlinkDeployment";
  private static final String JSON =
      """
      {
        "apiVersion": "flink.apache.org/v1beta1",
        "kind": "FlinkDeployment",
        "metadata": {"name": "basic"},
        "spec": {
          "flinkConfiguration": {
            "taskmanager.numberOfTaskSlots": "2",
            "state": {"backend": {"type": "rocksdb"}}
          }
        }
      }
      """;

  @TempDir Path temp;

  @Test
  void given_originalJar_when_unmarshalledWithFabric8v8_then_flinkConfigurationIsLost()
      throws Exception {
    var underTest = getClass().getClassLoader().loadClass(FLINK_DEPLOYMENT);

    assertThat(flinkConfiguration(underTest)).isEmpty();
  }

  @Test
  void given_transformedJar_when_unmarshalledWithFabric8v8_then_flinkConfigurationIsRead()
      throws Exception {
    var transformed = transform();

    try (var loader = new ChildFirstLoader(transformed)) {
      var underTest = loader.loadClass(FLINK_DEPLOYMENT);

      assertThat(flinkConfiguration(underTest))
          .containsExactlyInAnyOrderEntriesOf(
              Map.of(
                  "taskmanager.numberOfTaskSlots", "2",
                  "state.backend.type", "rocksdb"));
    }
  }

  @Test
  void given_originalJar_when_transformed_then_onlyTheReadTreeUrlCallFailsTheLinkCheck() {
    var underTest = transformer(List.of());

    var result = underTest.transform(apiJar(), temp.resolve("api-jackson3.jar"));

    assertThat(result.report().errors())
        .extracting(LinkProblem::className, LinkProblem::reference)
        .containsExactly(
            tuple(
                "org/apache/flink/kubernetes/operator/api/validation/CrdCompatibilityChecker",
                "tools.jackson.databind.ObjectMapper.readTree(Ljava/net/URL;)Ltools/jackson/databind/JsonNode;"));
  }

  private Path transform() {
    var result =
        transformer(List.of(API_PACKAGE + "validation.CrdCompatibilityChecker"))
            .transform(apiJar(), temp.resolve("api-jackson3.jar"));
    assertThat(result.report().hasErrors()).as(result.report().format()).isFalse();
    return temp.resolve("api-jackson3.jar");
  }

  private static JacksonTransformer transformer(List<String> excludes) {
    var classpath =
        Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
            .map(Path::of)
            .filter(p -> !p.equals(apiJar()))
            .toList();
    return JacksonTransformer.builder(Direction.TO_JACKSON_3)
        .classpath(classpath)
        .excludes(excludes)
        .build();
  }

  private static Path apiJar() {
    try {
      var type = Class.forName(FLINK_DEPLOYMENT);
      return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
    } catch (ClassNotFoundException | URISyntaxException e) {
      throw new IllegalStateException(e);
    }
  }

  @SuppressWarnings("unchecked")
  private static Map<String, String> flinkConfiguration(Class<?> deploymentType) throws Exception {
    var deployment = new KubernetesSerialization().unmarshal(JSON, deploymentType);
    var spec = deploymentType.getMethod("getSpec").invoke(deployment);
    var configuration = spec.getClass().getMethod("getFlinkConfiguration").invoke(spec);
    if (configuration == null) {
      return Map.of();
    }
    return (Map<String, String>)
        configuration.getClass().getMethod("asFlatMap").invoke(configuration);
  }

  /// Loads the operator API from the transformed jar and everything else from the test classpath.
  private static final class ChildFirstLoader extends URLClassLoader {
    ChildFirstLoader(Path jar) throws MalformedURLException {
      super(new URL[] {jar.toUri().toURL()}, ChildFirstLoader.class.getClassLoader());
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
      if (!name.startsWith(API_PACKAGE)) {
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
