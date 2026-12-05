# Jackson Transformer

Jackson Transformer turns classes and jars compiled against **Jackson 2** into **Jackson 3**
ones, and back. It exists so a library can support both Jackson majors without maintaining two
code bases. It works the way Eclipse Transformer turns a `javax` jar into a `jakarta` one.
Your project keeps building against the Jackson it uses today and also publishes a jar for the
other major, for example `my-lib-1.0-jackson3.jar`. It can also run your existing unit tests
against that jar to prove it works.

You don't configure anything. A project on Jackson 2 gets a `jackson3` jar. A project on
Jackson 3 gets a `jackson2` jar. The version of `jackson-core` or `jackson-databind` on the
classpath decides which.

| Use it from | Setup |
|---|---|
| [Maven, as an extension](maven-extension.md) | the plugin with `<extensions>true</extensions>`, or `.mvn/extensions.xml` without a pom change |
| [Maven, as a plugin](maven-plugin.md) | the `transform` and `test` goals |
| [Gradle](gradle.md) | a settings plugin for every project, or a project plugin |
| [Ant and Ivy](ant-ivy.md) | `<jt:transform>` and `<jt:test>` |
| [CLI](cli.md) | `java -jar jackson-transformer-cli.jar in.jar out.jar` |

Start with [Getting started](getting-started.md). To learn why renaming packages is not enough,
read [How it works](how-it-works.md).
