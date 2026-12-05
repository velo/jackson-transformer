# Maven extension

As an extension, the plugin binds itself to every `jar` module of the build:

- `transform` runs in `package` and attaches `<artifactId>-<version>-jackson3.jar` (or
  `-jackson2.jar`), so `install` and `deploy` publish it.
- `test` runs in `verify` and runs the module's tests against the transformed classes.

A module without `jackson-core` or `jackson-databind` is skipped quietly. A module with both
majors fails and asks you to set `to`.

## As a core extension

The extension then applies to the whole build and needs no change to any pom:

```xml title=".mvn/extensions.xml"
<extensions>
  <extension>
    <groupId>com.marvinformatics.jackson</groupId>
    <artifactId>jackson-transformer-maven-plugin</artifactId>
    <version>VERSION</version>
  </extension>
</extensions>
```

## As a build extension

```xml
<plugin>
  <groupId>com.marvinformatics.jackson</groupId>
  <artifactId>jackson-transformer-maven-plugin</artifactId>
  <version>VERSION</version>
  <extensions>true</extensions>
</plugin>
```

A module whose pom already declares executions of the plugin keeps them, and nothing is added
to it.

## Opting out

| Property | Effect |
|---|---|
| `jackson-transformer.skip=true` | no transformation and no tests for that module |
| `jackson-transformer.test.skip=true` | transforms, but does not run the tests |
| `skipTests` / `maven.test.skip` | as for Surefire |

Set them in a module's `<properties>` or with `-D` on the command line. Every
[plugin parameter](maven-plugin.md) still works as a user property, for example
`-Djackson-transformer.jackson2Defaults=true`.
