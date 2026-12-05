# How it works

Jackson 3 moved `com.fasterxml.jackson.{core,databind,…}` to `tools.jackson.…`. It also
changed the API, so renaming packages is not enough. Worse, the JVM silently ignores an
annotation class it cannot find, so a half-migrated class still loads and quietly misbehaves.
The transformer works in four passes.

## 1. Renames

ASM remaps packages and types everywhere they appear: signatures, annotations, catch tables,
string literals that name a Jackson class, and `META-INF/services` files. The table
[`jackson-2-3.mappings`](https://github.com/velo/jackson-transformer/blob/main/jackson-transformer-core/src/main/resources/com/marvinformatics/jackson/transformer/jackson-2-3.mappings)
is derived from OpenRewrite's `UpgradeJackson_2_3` recipe:

```text
package com/fasterxml/jackson/databind/ tools/jackson/databind/
type    com/fasterxml/jackson/databind/JsonDeserializer tools/jackson/databind/ValueDeserializer
method  com/fasterxml/jackson/databind/JsonNode fields ()Ljava/util/Iterator; properties ()Ljava/util/Set; java/util/Collection.iterator ()Ljava/util/Iterator;
```

`com.fasterxml.jackson.annotation` is used by both majors and never moves. The 3 → 2 direction
reads the same table backwards. A rule marked `>` only applies from 2 to 3.

## 2. Call-site rules

A rule applies only when the original reference does not resolve against the target jars:

- `fields()` becomes `properties().iterator()`.
- From 3 to 2, `properties()`, `propertyNames()` and `values()` used as a collection (`forEach`,
  `stream`, `size`, `contains`) become `fields()` and similar. A private helper added to the
  calling class copies the iterator into an unmodifiable `List` or `Set`. A plain `for` loop
  just drops the `iterator()` call.
- A method that now returns the generator (`writeStringProperty`) has its result popped where
  the caller expected `void`.
- When exactly one overload fits through a wider parameter or a narrower return type, that
  overload is used, with a cast where needed.
- An override of a method that is `final` in the target is renamed, for example `asText()` →
  `asString()`.
- Jackson 3 dropped `readTree(URL)`, `readValue(URL, …)` and `readValues(URL, …)` on a mapper or
  reader. These calls read from `url.openStream()` instead. A private helper function closes the
  stream. However, for `readValues`, the iterator keeps the stream open to continue reading.

## Mapper mutators

Jackson 3 mappers are immutable: they cannot be changed after they are made. Methods like
`registerModule`, `configure`, `enable`, `disable`, `setSerializationInclusion`, and
`setPropertyNamingStrategy` are no longer on the mapper itself. These methods, along with the other
setters listed as `rebuild>` rules, have moved to the builder.

From 2 to 3, a call such as `mapper.registerModule(m)` becomes a private helper. That helper runs
`mapper.rebuild().addModule(m).build()`. The result is then stored back where the mapper came from:

| Receiver | Rewritten |
|---|---|
| a local variable (not a parameter) | yes |
| a field of this class, `this.mapper` or static | yes; a `final` one loses `final`, with a note |
| `new ObjectMapper()…` chained | yes, nothing to store |
| the result of a method call | yes, with a note that the original is unchanged |
| a parameter, another object's field, a `final` field of another class | no, the link check reports it |
| an interface constant, outside the interface's initializer | no, the link check reports it |

If you take a reader, writer, or alias from the mapper before the call, it will keep the old
configuration. Any other reference to that same mapper will also keep the old configuration. The
build notes an alias held in another local variable.

## 3. Defaults

`new ObjectMapper()` has different defaults in Jackson 3; for example, properties are sorted
alphabetically. By default this is reported as a note. With `jackson2Defaults`, the call is
rewritten to `JsonMapper.builderWithJackson2Defaults().build()`.

## 4. Link check

Each class in the result is checked against the target classpath. The check reports these
problems:

| Problem | Severity |
|---|---|
| reference to the old major left over | error |
| missing class, method or field | error |
| override of a final method | error |
| unimplemented abstract method | error |
| reference into a jar not on the classpath | warning |

Any error fails the build. `excludes` turns a class's errors into warnings, for code you know
never runs.

## Detecting the direction

| Integration | Signal |
|---|---|
| Maven, Gradle | major version of the resolved `jackson-core` / `jackson-databind`, ignoring test scope |
| Ant | version from the jars' `pom.properties` or file names, else the input's class references |
| CLI | the input's class references |

`jackson-annotations` is 2.x for both majors, so it is ignored. If the project uses both majors,
the build fails. If it uses neither, the build also fails, except in the extension and settings
plugins, which skip that module or project.
