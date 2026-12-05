# AGENTS.md

Guidance for coding agents working on this repository.

## Layout

- `jackson-transformer-core`: the engine (`JacksonTransformer`), the mapping table
  `src/main/resources/com/marvinformatics/jackson/transformer/jackson-2-3.mappings`, the call-site
  rewriter and the link checker.
- `jackson-transformer-cli`: shaded executable jar (picocli); bundles Jackson 2 and 3 core,
  databind and annotations as the default link-check classpath.
- `jackson-transformer-junit-runner`: tiny JUnit Platform launcher main the Maven `test` goal forks.
- `jackson-transformer-maven-plugin`: `transform` and `test` goals, plus
  `JacksonTransformerLifecycleParticipant`, which binds them when the plugin is loaded as a core or
  build extension; invoker ITs in `src/it`.
- `jackson-transformer-ant`: `antlib:com.marvinformatics.jackson.transformer.ant` (`transform`,
  `test`); its test runs an offline Ivy build (`src/test/resources/ivy-sample`) against the local
  Maven repository.
- `jackson-transformer-acceptance`: real-world acceptance tests (Flink operator API on fabric8 8);
  never installed or published.
- `jackson-transformer-gradle-plugin`: separate Gradle build (Kotlin DSL) that consumes the core
  from `mavenLocal`; project plugin `com.marvinformatics.jackson-transformer` and settings plugin
  `com.marvinformatics.jackson-transformer.settings`; TestKit tests in `src/functionalTest`.
- `docs/` + `mkdocs.yml`: MkDocs Material site, versioned with `mike`. `docs/hooks/maven_reference.py`
  renders the goal reference from the built `plugin.xml`; CI copies javadoc into `docs/api/`
  (ignored by git).

## Commands

Never `cd`; use absolute paths, `mvnw -f`, `gradlew -p`.

```shell
./mvnw -B install                                   # everything, including invoker ITs
./mvnw -B -f jackson-transformer-core/pom.xml test  # core only (after installing the parent once)
./mvnw spotless:apply                               # format Java (google-java-format) and poms
./mvnw -B -Prelease -Dgpg.skip verify               # check sources/javadoc jars build
./jackson-transformer-gradle-plugin/gradlew -p jackson-transformer-gradle-plugin build
```

Docs, without npm or a local Python (after `./mvnw install -DskipTests`):

```shell
docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp -v "$PWD":/work -w /work python:3.13-slim \
  sh -c 'pip install -q --user -r docs/requirements.txt && python -m mkdocs build --strict --site-dir target/site'
```

The Gradle build needs `./mvnw install` first; it reads its version and the default Jackson
versions from the root `pom.xml`. CI builds Maven, then Gradle.

## Conventions

- Java 17 bytecode (`maven.compiler.release` 17), built on JDK 21+ (CI uses 25, so javadoc renders
  `///` comments). No pattern-matching `switch`.
- Mojo parameters and goals keep `/** */` javadoc: the plugin descriptor, and so the generated goal
  reference, only reads that form.
- Every dependency and plugin version is a property in the root `pom.xml`.
- Tests: JUnit 5/6 + AssertJ, `given_when_then` names, `underTest` for the subject; no
  `containsAnyOf`/`satisfiesAnyOf`; let exceptions surface.
- `var` for locals, imports instead of fully qualified names, `///` Markdown doc comments, one
  sentence by default; few comments.
- New mapping rules go in the `.mappings` file, never in code. `MappingIntegrityTest` checks every
  rule against the real Jackson 2 and 3 jars; extend the test classpath when adding a dataformat.
- A behaviour the transformer cannot express must surface through the link check, never be
  silently skipped.
- Convention over configuration: the direction comes from `DirectionDetector`, by the major
  version of the resolved `jackson-core`/`jackson-databind` (plugins, Ant) or the input's class
  references (CLI, Ant fallback); every setting is an override. Both majors fail with a message
  naming the explicit setting; neither fails too, except in the Maven extension and the Gradle
  settings plugin, which skip the module. Each integration keeps a test per direction.
- Commits: `git commit -s -S -m "<single line>"`, no co-author or tool attribution.

## Releasing

Publishing a GitHub release `vX.Y.Z` sets the Maven version, deploys to Maven Central (`release`
profile: sources, javadoc, GPG, `central-publishing-maven-plugin`) and publishes the Gradle plugin.
Pushes to `main` deploy snapshots. Secrets: `GPG_PRIVATE_KEY`, `MAVEN_SETTINGS_SERVER_CENTRAL`,
`GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET`.

The `docs` job builds the site with `--strict` on every run. It publishes to the `gh-pages`
branch with `mike`: `dev` on a push to `main`, and `<version>` plus the `latest` alias (the
default) on a release.

## Dependabot

Every version Dependabot bumps lives where it can see it: Maven plugin and dependency versions as
`<artifactId>.version` properties in the root `pom.xml`, Gradle plugin versions in
`jackson-transformer-gradle-plugin/build.gradle.kts` and its wrapper, actions pinned by SHA in
`.github/workflows`, docs tooling in `docs/requirements.txt`. Keep a hand-written version there.
`auto-merge-dependabot.yml` approves each Dependabot PR and queues a squash merge that waits for
the required checks; GitHub Actions bumps are merged by a human.
