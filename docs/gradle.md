# Gradle

## Settings plugin: every project

```kotlin title="settings.gradle.kts"
plugins {
    id("com.marvinformatics.jackson-transformer.settings") version "VERSION"
}
```

The settings plugin applies the project plugin to every Java project whose main classpath has
`jackson-core` or `jackson-databind`. Other projects are left alone. To opt a project out, add
`jackson-transformer.skip=true` to its `gradle.properties`.

## Project plugin: one project

```kotlin title="build.gradle.kts"
plugins {
    java
    id("com.marvinformatics.jackson-transformer") version "VERSION"
}
```

| Task | Part of | Does |
|---|---|---|
| `jacksonTransformJar` | `assemble` | writes `build/libs/<name>-<version>-jackson3.jar` (or `-jackson2`) and adds it to every `maven-publish` publication |
| `jacksonTransformClasses`, `jacksonTransformTestClasses` | | transform the main and test outputs |
| `jacksonTest` | `check` | a `Test` task over the transformed test classes, with the other major's Jackson added to the test runtime classpath |

The direction is detected from the main compile and runtime classpaths, without any settings.
The `jacksonTransformer` extension holds the overrides:

```kotlin
jacksonTransformer {
    to = "3"                         // instead of detecting it
    jacksonVersion = "3.0.1"         // instead of the version the plugin was built with
    classifier = "jackson3"
    excludes.add("**.LegacyLoader")  // link errors in this class only warn
    jackson2Defaults = true          // new ObjectMapper() keeps Jackson 2 defaults
    failOnLinkError = true
}
```

`excludes` also reads the `jackson-transformer.excludes` Gradle property, comma-separated, so
`./gradlew build -Pjackson-transformer.excludes=org/example/**/Legacy*` needs no build script
change. `jacksonTest` keeps your own Jackson next to the other major, so a test library still on
it keeps working; filter tests out of it like any `Test` task.

The [javadoc](reference/api.md) documents the extension and the task types.
