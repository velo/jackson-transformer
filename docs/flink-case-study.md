# Case study: the Flink Kubernetes operator API

`flink-kubernetes-operator-api` 1.16.1 is compiled against Jackson 2. fabric8 8 runs on
Jackson 3. When fabric8 8 reads a `FlinkDeployment` with the original jar, `flinkConfiguration`
comes back **empty**. Nothing fails: the Jackson 2 annotations on the field are invisible to
Jackson 3.

Run the CLI with Jackson 3 core, databind, annotations and dataformat-yaml on the classpath:

```text
Transformed 115 class(es), 0 resource(s), 10 member rewrite(s)
NOTE org.apache.flink.kubernetes.operator.api.utils.SpecUtils.<clinit> creates new ObjectMapper(); Jackson 3 defaults differ (see --jackson2-defaults)
Link check: 1 error(s), 0 warning(s)
  ERROR org.apache.flink.kubernetes.operator.api.validation.CrdCompatibilityChecker in getSchema(Ljava/lang/String;)Ltools/jackson/databind/JsonNode;: method not found: tools.jackson.databind.ObjectMapper.readTree(Ljava/net/URL;)Ltools/jackson/databind/JsonNode;
```

`readTree(URL)` has no Jackson 3 equivalent, and `CrdCompatibilityChecker` is a build-time tool,
so exclude it:

```shell
java -jar jackson-transformer-cli.jar flink-kubernetes-operator-api-1.16.1.jar out.jar \
    --classpath "$JACKSON3_JARS" --exclude '**.CrdCompatibilityChecker' --jackson2-defaults
```

With the transformed jar, fabric8 8 reads the `FlinkDeployment` with its `flinkConfiguration`
intact. The project's acceptance test checks both outcomes on every build: the original jar
loses the configuration and the transformed jar keeps it.
