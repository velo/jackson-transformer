# Maven extension

As an extension, the plugin binds itself to every `jar` module of the build:

- `transform` runs in `package` and attaches `<artifactId>-<version>-jackson3.jar` (or
  `-jackson2.jar`), so `install` and `deploy` publish it.
- `test` runs in `verify` and runs the module's tests against the transformed classes.

A module without `jackson-core` or `jackson-databind` is skipped quietly. A module with both
majors fails and asks you to set `to`.

Maven 3.8, 3.9, 3.10 and 4 are supported; CI runs the integration tests on each.

## As a build extension

Declare the plugin with `<extensions>true</extensions>` in the parent pom. Maven loads a build
extension for the whole build, so it binds every `jar` module even when only one module's pom
declares it. To transform only some modules, [declare executions](maven-plugin.md) in those
modules instead.

```xml title="pom.xml"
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

A module whose pom already declares executions of the plugin keeps them, and nothing is added
to it.

## Without a pom change

As a core extension the plugin applies to the whole build, and no pom changes:

```xml title=".mvn/extensions.xml"
<extensions>
  <extension>
    <groupId>com.marvinformatics.jackson</groupId>
    <artifactId>jackson-transformer-maven-plugin</artifactId>
    <version>VERSION</version>
  </extension>
</extensions>
```

## Opting out

| Property | Effect |
|---|---|
| `jackson-transformer.skip=true` | no transformation and no tests for that module |
| `jackson-transformer.test.skip=true` | transforms, but does not run the tests |
| `skipTests` / `maven.test.skip` | as for Surefire |

Set them in a module's `<properties>` or with `-D` on the command line. Every
[plugin parameter](maven-plugin.md) still works as a user property, for example
`-Djackson-transformer.jackson2Defaults=true`. List parameters take a comma-separated value, so
a build can be tuned without a pom:

| Property | Effect |
|---|---|
| `jackson-transformer.excludes` | class globs whose link errors only warn, e.g. `org/example/**/Legacy*` |
| `jackson-transformer.includes` | test class name regexes to run, instead of the Surefire defaults |
| `jackson-transformer.testExcludes` | test class name regexes not to run against the transformed classes |
