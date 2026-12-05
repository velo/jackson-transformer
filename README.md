# Jackson Transformer

Turns classes and jars compiled against **Jackson 2** into **Jackson 3** ones (and, experimentally,
back), the way Eclipse Transformer produces a `jakarta` jar from a `javax` one. It ships as a
library, a CLI, a Maven plugin and a Gradle plugin, and it can run your existing unit tests
against the transformed classes to prove the result works.

## Why a rename is not enough

Jackson 3 moved `com.fasterxml.jackson.{core,databind,…}` to `tools.jackson.…`, but it also
changed the API:

- types were renamed: `JsonDeserializer` → `ValueDeserializer`, `SerializerProvider` →
  `SerializationContext`, `JsonProcessingException` → `JacksonException`, `Module` →
  `JacksonModule`, …
- methods were renamed or changed shape: `JsonNode.fields()` returned an `Iterator`, Jackson 3's
  `properties()` returns a `Set`; `JsonGenerator.writeStringField(..)` returned `void`,
  `writeStringProperty(..)` returns the generator; `ObjectNode.put(String, JsonNode)` is gone;
- `com.fasterxml.jackson.annotation` is shared by both versions and must **not** move;
- `new ObjectMapper()` has different defaults (for example properties are sorted alphabetically).

A missing annotation class is silently ignored by the JVM, so a half-migrated class still loads
and quietly misbehaves. The transformer therefore:

1. remaps packages and types (including annotations, signatures, catch tables, string literals
   that name a Jackson class, and `META-INF/services`) with ASM;
2. rewrites call sites whose name or signature changed: `fields()` becomes
   `properties().iterator()`, fluent results are popped where the caller expected `void`, a
   wider parameter or narrower return type is picked when that is the only match;
3. renames overrides that would otherwise override a now-`final` method (`asText()` →
   `asString()`);
4. optionally rewrites `new ObjectMapper()` to `JsonMapper.builderWithJackson2Defaults().build()`;
5. **link-checks** the result: every Jackson type, method and field reference must resolve
   against the target Jackson jars, no reference to the old major may remain, no override of a
   final method and no unimplemented abstract method. Anything else fails the build.

The mapping rules live in one data file,
[`jackson-2-3.mappings`](jackson-transformer-core/src/main/resources/com/marvinformatics/jackson/transformer/jackson-2-3.mappings),
derived from OpenRewrite's `UpgradeJackson_2_3` recipe. The 3 → 2 direction inverts it.

## Maven

```xml
<plugin>
  <groupId>com.marvinformatics.jackson</groupId>
  <artifactId>jackson-transformer-maven-plugin</artifactId>
  <version>${jackson-transformer.version}</version>
  <executions>
    <execution>
      <goals>
        <goal>transform</goal> <!-- attaches target/<name>-jackson3.jar -->
        <goal>test</goal>      <!-- runs src/test against Jackson 3 -->
      </goals>
    </execution>
  </executions>
</plugin>
```

| Parameter | Default | |
|---|---|---|
| `to` | `3` | target major, `3` or `2` |
| `classifier` | `jackson3` / `jackson2` | classifier of the attached jar |
| `jacksonVersion` | the version the plugin was built with | target Jackson version |
| `excludes` | | class globs (`**` spans packages) whose link errors only warn |
| `jackson2Defaults` | `false` | rewrite `new ObjectMapper()` to keep Jackson 2 defaults |
| `failOnLinkError` | `true` | |
| `includes` (`test`) | JUnit's standard pattern | test class name regexes |
| `argLine` (`test`) | | JVM arguments of the forked test JVM |

The `test` goal transforms `target/classes` and `target/test-classes`, swaps every Jackson 2
dependency of the test classpath for its Jackson 3 counterpart (`jackson-datatype-jsr310` and
`-jdk8` are built into Jackson 3 and dropped), and runs the tests on the JUnit Platform in a
forked JVM. It needs JUnit Platform tests (JUnit 5 or 6).

## Gradle

```kotlin
plugins {
    java
    id("com.marvinformatics.jackson-transformer") version "<version>"
}

jacksonTransformer {
    to = "3"
    excludes.add("**.LegacyLoader")
}
```

`jacksonTransformJar` (part of `assemble`) writes `build/libs/<name>-<version>-jackson3.jar` and
adds it to every `maven-publish` publication. `jacksonTest` (part of `check`) is a `Test` task
over the transformed test classes and a Jackson 3 test runtime classpath.

## CLI

```shell
java -jar jackson-transformer-cli.jar app.jar app-jackson3.jar --to 3
java -jar jackson-transformer-cli.jar classes/ classes-jackson3/ --to 3 \
    --classpath jackson-databind-3.jar:jackson-core-3.jar:jackson-dataformat-yaml-3.jar \
    --exclude '**.CrdCompatibilityChecker' --jackson2-defaults
```

Without `--classpath` the link check uses Jackson core and databind bundled in the CLI; pass the
target dataformats and modules your code uses. The exit code is `1` when the link check fails.

## Link check output

Running the CLI on `flink-kubernetes-operator-api` 1.16.1, with Jackson 3 core, databind,
annotations and dataformat-yaml on `--classpath`:

```text
Transformed 115 class(es), 0 resource(s), 10 member rewrite(s)
NOTE org.apache.flink.kubernetes.operator.api.utils.SpecUtils.<clinit> creates new ObjectMapper(); Jackson 3 defaults differ (see --jackson2-defaults)
Link check: 1 error(s), 0 warning(s)
  ERROR org.apache.flink.kubernetes.operator.api.validation.CrdCompatibilityChecker in getSchema(Ljava/lang/String;)Ltools/jackson/databind/JsonNode;: method not found: tools.jackson.databind.ObjectMapper.readTree(Ljava/net/URL;)Ltools/jackson/databind/JsonNode;
```

`ObjectMapper.readTree(URL)` has no Jackson 3 equivalent. Exclude the class if it is never used at
runtime, as the acceptance test does; the transformed jar then deserialises `FlinkDeployment`
through fabric8 8 (Jackson 3) with its `flinkConfiguration` intact, where the original jar reads
it back empty.

## Limitations

- Only what the mapping table and the generic fallbacks cover is rewritten; everything else is
  reported by the link check rather than guessed. The `ObjectMapper` mutators that Jackson 3
  replaced with builders (`configure`, `registerModule`, `setSerializationInclusion`, …) are
  reported, not rewritten.
- Jackson 3 exceptions are unchecked. Code that caught `IOException` to handle a Jackson failure
  still links but no longer catches it.
- Dependencies of your project that are themselves compiled against Jackson 2 are not transformed
  by the plugins; transform them with the CLI first.
- The 3 → 2 direction is experimental: it inverts the same table and is only covered by a
  round-trip test.

## Building

See [AGENTS.md](AGENTS.md). Licensed under the [Apache License 2.0](LICENSE); see [NOTICE](NOTICE).
