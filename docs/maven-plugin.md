# Maven plugin

To bind the goals yourself, declare the plugin with executions:

```xml
<plugin>
  <groupId>com.marvinformatics.jackson</groupId>
  <artifactId>jackson-transformer-maven-plugin</artifactId>
  <version>VERSION</version>
  <executions>
    <execution>
      <goals>
        <goal>transform</goal> <!-- package: attaches -jackson3.jar or -jackson2.jar -->
        <goal>test</goal>      <!-- integration-test: tests against the other major -->
      </goals>
    </execution>
  </executions>
</plugin>
```

Every parameter is an override:

```xml
<configuration>
  <to>3</to>                                    <!-- instead of detecting it -->
  <jacksonVersion>3.0.1</jacksonVersion>        <!-- instead of the version the plugin was built with -->
  <jackson2Defaults>true</jackson2Defaults>     <!-- new ObjectMapper() keeps Jackson 2 defaults -->
  <excludes>
    <exclude>**.LegacyLoader</exclude>          <!-- link errors in this class only warn -->
  </excludes>
</configuration>
```

## How `test` works

1. `test` transforms `target/classes` and `target/test-classes`.
2. It adds the other-major counterpart of each Jackson dependency to the test classpath. It puts
   these ahead of your own Jackson, which stays. Because the majors use different packages, a test
   library still on your major keeps working. Jackson 3 already includes `jackson-datatype-jsr310`
   and `-jdk8`, so those do not have a counterpart.
3. It forks a JVM and runs the tests on the JUnit Platform, with a launcher that matches your
   `junit-platform-engine`.

The tests must run on the JUnit Platform (JUnit 5 or 6). `includes` and `testExcludes` take
test class name regular expressions, for a test that cannot run against the other major.

Every goal and parameter is listed in the [goal reference](reference/maven-goals.md).

## ASM version

The plugin depends on ASM like any library, without shading or relocating it. When another
plugin or extension in the build needs a different ASM, override it in the plugin's own
dependencies:

```xml
<plugin>
  <groupId>com.marvinformatics.jackson</groupId>
  <artifactId>jackson-transformer-maven-plugin</artifactId>
  <version>VERSION</version>
  <dependencies>
    <dependency>
      <groupId>org.ow2.asm</groupId>
      <artifactId>asm</artifactId>
      <version>9.9</version>
    </dependency>
    <!-- likewise asm-commons, asm-tree and asm-analysis -->
  </dependencies>
</plugin>
```
