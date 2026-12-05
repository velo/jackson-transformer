# Getting started

This example takes a library on Jackson 2 and also ships it for Jackson 3. Add the plugin as a
build extension:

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

To try it without changing the pom, list the same plugin in `.mvn/extensions.xml` instead; see
[Maven extension](maven-extension.md#without-a-pom-change).

Then build as usual:

```shell
./mvnw install
```

```text
[INFO] --- jackson-transformer:VERSION:transform (jackson-transformer-transform) @ my-lib ---
[INFO] Detected target: jackson3
[INFO] Transformed 42 class(es), 1 resource(s), 7 member rewrite(s): target/my-lib-1.0.jar
[INFO] Link check passed: every Jackson reference resolves.
[INFO] --- jackson-transformer:VERSION:test (jackson-transformer-test) @ my-lib ---
[INFO] Running tests against jackson3 classes
[INFO] Transformed tests run: 118, failures: 0, aborted: 0, skipped: 0
[INFO] Installing target/my-lib-1.0-jackson3.jar to ~/.m2/repository/…/my-lib-1.0-jackson3.jar
```

Consumers on Jackson 3 depend on the classifier:

```xml
<dependency>
  <groupId>com.example</groupId>
  <artifactId>my-lib</artifactId>
  <version>1.0</version>
  <classifier>jackson3</classifier>
</dependency>
```

The build does three things:

1. **Detects the direction.** `jackson-databind` 2.x on the classpath means the target is
   Jackson 3. A project that uses 3.x gets a `jackson2` jar instead.
2. **Transforms and link-checks** the jar against the other major's Jackson. If any reference
   cannot be resolved, the build fails. A class that is only half migrated never ships.
3. **Runs your tests** against the transformed classes with the other major added to the test
   classpath. Your own Jackson stays, so a test library still on it keeps working.

When the link check fails, read [How it works](how-it-works.md#4-link-check) and
[Limitations](limitations.md). You can fix the code, exclude a class that never runs, or set
`failOnLinkError` to `false`.
