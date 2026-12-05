# Case study: the Flink Kubernetes operator API

`flink-kubernetes-operator-api` 1.16.1 is compiled against Jackson 2. fabric8 8 runs on
Jackson 3. When fabric8 8 reads a `FlinkDeployment` with the original jar, `flinkConfiguration`
comes back **empty**. Nothing fails: the Jackson 2 annotations on the field are invisible to
Jackson 3.

Run the CLI with Jackson 3 core, databind, dataformat-yaml and `jackson-annotations` on the
classpath:

```text
Transformed 115 class(es), 0 resource(s), 11 member rewrite(s)
NOTE org.apache.flink.kubernetes.operator.api.utils.SpecUtils.<clinit> creates new ObjectMapper(); Jackson 3 defaults differ (see --jackson2-defaults)
Link check passed: every Jackson reference resolves.
```

`CrdCompatibilityChecker` calls `readTree(URL)`, which Jackson 3 dropped; it now reads from
`url.openStream()`. With the transformed jar, fabric8 8 reads the `FlinkDeployment` with its
`flinkConfiguration` intact. The project's acceptance test checks both outcomes on every build:
the original jar loses the configuration and the transformed jar keeps it.

## The operator's own build

`scripts/flink-operator-acceptance.sh` builds the operator's `main` branch with the extension
and no pom change. The link check passes for the main and test classes, and 41 of the module's
42 tests pass against the Jackson 3 classes. `ConfigObjectNodeTest` registers a module on a
`final` mapper field, which is rebuilt and stored back.

`FlinkConfigurationYamlSupportTest` is left out with
`-Djackson-transformer.testExcludes=.*FlinkConfigurationYamlSupportTest`: it reads a fabric8 7
`CustomResourceDefinition` with its own mapper, now on Jackson 3, but fabric8 7 models are
annotated for Jackson 2. That test needs fabric8 8, which the transformer does not provide.
