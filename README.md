# Jackson Transformer

Turns classes and jars compiled against **Jackson 2** into **Jackson 3** ones (and, experimentally,
back), the way Eclipse Transformer produces a `jakarta` jar from a `javax` one. It ships as a
library, a CLI, a Maven extension and plugin, Gradle settings and project plugins, and Ant tasks.
It can also run your existing unit tests against the transformed classes to prove the result
works.

It exists so a library can support both major versions of Jackson without maintaining two code
bases. You build against one version. Then, you publish the normal jar and a classifier jar for the
other version.

**Documentation: <https://velo.github.io/jackson-transformer/>**

There is nothing to configure: a project on Jackson 2 gets a `jackson3` jar, a project on
Jackson 3 gets a `jackson2` jar, built against the other major's default version. A project (or
jar) that uses both majors, or neither, fails with a message asking for the target.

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

## Maven extension

```xml
<!-- pom.xml -->
<build>
  <plugins>
    <plugin>
      <groupId>com.marvinformatics.jackson</groupId>
      <artifactId>jackson-transformer-maven-plugin</artifactId>
      <version>VERSION</version>
      <extensions>true</extensions>
    </plugin>
  </plugins>
</build>
```

Every `jar` module gets the `transform` goal bound to `package`. This goal attaches the `jackson3`
or `jackson2` jar for `install` or `deploy`. It also gets the `test` goal bound to `verify`. If a
module does not use Jackson, it is skipped.

To opt a module out, set `jackson-transformer.skip=true`. To skip only the tests, set
`jackson-transformer.test.skip=true`.

You can also apply this to the entire build without changing the pom. To do this, use the same
plugin listed in `.mvn/extensions.xml`:

```xml
<!-- .mvn/extensions.xml -->
<extensions>
  <extension>
    <groupId>com.marvinformatics.jackson</groupId>
    <artifactId>jackson-transformer-maven-plugin</artifactId>
    <version>VERSION</version>
  </extension>
</extensions>
```

List parameters are user properties too. Separate their values with commas.

For example:
`-Djackson-transformer.excludes=com/example/legacy/**` or
`-Djackson-transformer.testExcludes=.*KubeApiTest`

Maven 3.8, 3.9, 3.10, and 4 are supported and tested.

## Maven plugin

```xml
<plugin>
  <groupId>com.marvinformatics.jackson</groupId>
  <artifactId>jackson-transformer-maven-plugin</artifactId>
  <version>VERSION</version>
  <executions>
    <execution>
      <goals>
        <goal>transform</goal>
        <goal>test</goal>
      </goals>
    </execution>
  </executions>
</plugin>
```

`to`, `classifier`, `jacksonVersion`, `excludes`, `jackson2Defaults` and `failOnLinkError` are
overrides; see the [goal reference](https://velo.github.io/jackson-transformer/latest/reference/maven-goals/).

## Gradle

```kotlin
// settings.gradle.kts: every project that has Jackson on its main classpath
plugins { id("com.marvinformatics.jackson-transformer.settings") version "VERSION" }

// or build.gradle.kts: one project
plugins { java; id("com.marvinformatics.jackson-transformer") version "VERSION" }
```

`jacksonTransformJar` (part of `assemble`) builds the classifier jar and adds it to every
`maven-publish` publication. `jacksonTest` (part of `check`) runs the tests against it. The
`jacksonTransformer { }` extension holds the overrides.

## Ant and Ivy

```xml
<project xmlns:jt="antlib:com.marvinformatics.jackson.transformer.ant">
  <jt:transform input="build/app.jar" output="build/app-jackson3.jar"
                classpathref="compile.path" targetclasspathref="jackson3.path"/>
  <jt:test classes="build/classes" testclasses="build/test-classes"
           classpathref="test.path" targetclasspathref="jackson3.path"/>
</project>
```

With Ivy, `ivy:cachepath` provides the paths and an `m:classifier="jackson3"` publication carries
the jar; no Ivy plugin is needed. See [Ant and Ivy](https://velo.github.io/jackson-transformer/latest/ant-ivy/).

## CLI

```shell
java -jar jackson-transformer-cli.jar app.jar app-jackson3.jar
java -jar jackson-transformer-cli.jar classes/ classes-jackson3/ --to 3 \
    --classpath jackson-databind-3.jar:jackson-core-3.jar:jackson-dataformat-yaml-3.jar \
    --exclude '**.LegacyLoader' --jackson2-defaults
```

Without `--to` the target is detected from the classes the input references. Without
`--classpath` the link check uses Jackson core and databind bundled in the CLI; pass the target
dataformats and modules your code uses. The exit code is `1` when the link check fails and `2`
when the direction cannot be detected.

## Limitations

Anything the transformer cannot rewrite is reported by the link check instead of being guessed.
See [Limitations](https://velo.github.io/jackson-transformer/latest/limitations/).

## Building

See [AGENTS.md](AGENTS.md). Licensed under the [Apache License 2.0](LICENSE); see [NOTICE](NOTICE).
