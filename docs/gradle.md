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

The `excludes` setting also reads the `jackson-transformer.excludes` Gradle property, as a
comma-separated list. For example, you can run `./gradlew build
-Pjackson-transformer.excludes=org/example/**/Legacy*` without changing your build script. The
`jacksonTest` task keeps your own Jackson next to the other major. This means a test library still
using your Jackson keeps working. You can filter tests out of it just like any other `Test` task.

The [javadoc](reference/api.md) documents the extension and the task types.

## ASM version

The plugin depends on ASM like any other library. It does not shade or relocate it. If another
plugin on the build classpath needs a different ASM version, constrain it where the plugin is
loaded: `settings.gradle.kts` for the settings plugin, otherwise the root `build.gradle.kts`:

```kotlin
buildscript {
    dependencies {
        constraints {
            listOf("asm", "asm-commons", "asm-tree", "asm-analysis").forEach {
                classpath("org.ow2.asm:$it") { version { strictly("9.9") } }
            }
        }
    }
}
```
