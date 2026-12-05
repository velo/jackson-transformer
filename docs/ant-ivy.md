# Ant and Ivy

Load the tasks from `jackson-transformer-ant`, along with its dependencies (`jackson-transformer-core`, ASM and
`jackson-transformer-junit-runner`):

```xml
<project xmlns:jt="antlib:com.marvinformatics.jackson.transformer.ant">
  <taskdef uri="antlib:com.marvinformatics.jackson.transformer.ant"
           resource="com/marvinformatics/jackson/transformer/ant/antlib.xml"
           classpathref="jackson-transformer.path"/>
```

## Tasks

```xml
<jt:transform input="build/my-lib-1.0.jar" output="build/my-lib-1.0-jackson3.jar"
              classpathref="compile.path" targetclasspathref="jackson3.path"/>

<jt:test classes="build/classes" testclasses="build/test-classes"
         classpathref="test.path" targetclasspathref="jackson3.path"/>
```

| Attribute | Task | |
|---|---|---|
| `input`, `output` | transform | a jar file or a folder of classes |
| `classes`, `testclasses` | test | the compiled main classes and test classes |
| `classpath` / `classpathref` | both | your own classpath: it decides the direction. Its non-Jackson jars back the link check and the tests |
| `targetclasspath` / `targetclasspathref` | both | the Jackson jars from the other major version; they replace yours for `transform`, and they come first during `test` |
| `to` | both | `3` or `2`, instead of detecting it |
| `excludes` | both | a comma-separated list of class patterns. If these have link errors, the tool only shows a warning |
| `jackson2defaults`, `failonlinkerror` | both | works the same way as in Maven |
| `includes`, `testexcludes`, `argline`, `workdir` | test | test class regexes to run or skip, JVM arguments for the fork, and the output folder |

The tasks find the direction in this order: the version of a `jackson-core` or
`jackson-databind` jar on `classpath`, read from its `META-INF/maven/**/pom.properties` or its
file name; then the Jackson classes the input references. Ant cannot resolve artifacts, so you
pass the other major's jars yourself. `jt:test` also needs `junit-platform-launcher` on
`classpath`.

## With Ivy

Ivy needs no plugin. One configuration resolves the other major's Jackson, `ivy:cachepath`
turns each configuration into a path, and a classifier publication carries the transformed jar:

```xml title="ivy.xml"
<ivy-module version="2.0" xmlns:m="http://ant.apache.org/ivy/maven">
  <info organisation="com.example" module="my-lib" revision="1.0"/>
  <configurations>
    <conf name="compile"/>
    <conf name="test" extends="compile"/>
    <conf name="jackson3"/>
  </configurations>
  <publications>
    <artifact name="my-lib" type="jar" ext="jar" conf="compile"/>
    <artifact name="my-lib" type="jar" ext="jar" conf="compile" m:classifier="jackson3"/>
  </publications>
  <dependencies>
    <dependency org="com.fasterxml.jackson.core" name="jackson-databind" rev="2.18.2" conf="compile->default"/>
    <dependency org="org.junit.jupiter" name="junit-jupiter" rev="5.11.4" conf="test->default"/>
    <dependency org="org.junit.platform" name="junit-platform-launcher" rev="1.11.4" conf="test->default"/>
    <dependency org="tools.jackson.core" name="jackson-databind" rev="3.0.1" conf="jackson3->default"/>
  </dependencies>
</ivy-module>
```

```xml title="build.xml"
<ivy:resolve file="ivy.xml"/>
<ivy:cachepath pathid="compile.path" conf="compile"/>
<ivy:cachepath pathid="test.path" conf="test"/>
<ivy:cachepath pathid="jackson3.path" conf="jackson3"/>
<!-- javac, jar -->
<jt:transform input="build/my-lib-1.0.jar" output="build/my-lib-1.0-jackson3.jar"
              classpathref="compile.path" targetclasspathref="jackson3.path"/>
<jt:test classes="build/classes" testclasses="build/test-classes"
         classpathref="test.path" targetclasspathref="jackson3.path"/>
<ivy:publish resolver="releases" pubrevision="1.0"
             artifactspattern="build/[artifact]-[revision](-[classifier]).[ext]"/>
```

The module's tests run this exact build, offline, against the local Maven repository.

## ASM version

The tasks depend on ASM like any library, without shading or relocating it. The `taskdef`
classpath is yours, so put the ASM version you need on it (`asm`, `asm-commons`, `asm-tree`,
`asm-analysis`) in place of the one Ivy resolved, for instance with an Ivy `override` rule in the
module that builds `jackson-transformer.path`.
