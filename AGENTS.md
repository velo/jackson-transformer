# AGENTS.md

Guidance for coding agents working on this repository.

fabric8 8 and Quarkus 4 moved to Jackson 3, while libraries such as
`flink-kubernetes-operator-api` are compiled against Jackson 2: its `ConfigObjectNode` (a
Jackson 2 `ObjectNode` with a Jackson 2 `@JsonDeserialize`) reads back empty under fabric8 8,
silently. Jackson 3 is not a package rename, so the transformer renames, applies call-site rules
and then link-checks the result. The Flink operator API is the reference acceptance case.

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
scripts/maven-its.sh ci/maven-3.9 ci/maven-3.10 ci/maven-4  # invoker ITs per Maven, in docker
JAVA_HOME=<jdk21> scripts/flink-operator-acceptance.sh      # Flink operator build, zero-config
```

Both scripts need `./mvnw install` first. The acceptance script clones the operator (or takes a
checkout with `-d`), writes its `.mvn/extensions.xml` and fails unless the link check and every
transformed test pass; CI runs it only on pushes.

Docs, without npm or a local Python (after `./mvnw install -DskipTests`):

```shell
docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp -v "$PWD":/work -w /work python:3.13-slim \
  sh -c 'pip install -q --user -r docs/requirements.txt && python -m mkdocs build --strict --site-dir target/site'
```

The Gradle build needs `./mvnw install` first; it reads its version and the default Jackson
versions from the root `pom.xml`.

CI (`.github/workflows/build.yml`): `warm-up` fills the Maven cache through
`.github/actions/setup-build` (keyed on every `pom.xml` and the wrapper; on a miss it runs the
unit tests once so the Surefire provider is cached). Then `test`, `maven-its (3.9|3.10|4)`,
`gradle` and `docs` run in parallel, offline with `-T 1C`. The aggregate `build` job needs
`test`, `maven-its` and `gradle`; `deploy` and `publish-docs` need `build` and `docs`.
`flink-operator` runs `scripts/flink-operator-acceptance.sh` on pushes and manual runs only and
gates nothing, because it builds the operator's moving `main`.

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
- Feature parity: every user-facing feature lands in all integrations (Maven plugin and extension,
  Gradle project and settings plugin, Ant/Ivy, CLI) and in the docs in the same change.
- Docs and examples lead with the plugin declared in the pom with `<extensions>true</extensions>`;
  `.mvn/extensions.xml` is the no-pom-change alternative.
- Maven support: the plugin compiles against the Maven API in `maven.version` (it may move) and
  declares 3.9.0 as its minimum (`<prerequisites>`, which becomes `requiredMavenVersion`). The
  `maven-its` CI matrix runs the invoker ITs on the 3.9 floor, the latest 3.x and the latest 4.x,
  each pinned by a one-line, never-built `ci/maven-*/Dockerfile` that Dependabot bumps. The
  build's own wrapper stays below 3.10, which breaks the Central bundle.
- Commits: `git commit -s -S -m "<single line>"`, no co-author or tool attribution.
- Never commit, push, release or change repository settings unless the user asks in that prompt.
  `main` is protected (required checks `build` and `docs`; admins bypass), so changes go through a
  pull request.

## Releasing

Before a release, run the full Maven, Gradle and docs builds and the Flink operator acceptance
script locally. Releases are irreversible: a Central version cannot be replaced. A failed release
that published nothing may be redone by deleting the release and its tag
(`gh release delete --cleanup-tag`) and creating it again. Docs for the version are published on
every release, never skipped.

Publishing a GitHub release `vX.Y.Z` sets the Maven version, deploys to Maven Central (`release`
profile: sources, javadoc, GPG, `central-publishing-maven-plugin`) and publishes the Gradle plugin.
Pushes to `main` deploy snapshots. Secrets: `GPG_PRIVATE_KEY`, `MAVEN_SETTINGS_SERVER_CENTRAL`,
`GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET`.

The `docs` job builds the site with `--strict` on every run; `publish-docs` publishes it to the
`gh-pages` branch with `mike`: `dev` on a push to `main`, and `<version>` plus the `latest` alias (the
default) on a release.

The Gradle Plugin Portal verifies plugin ids under `com.marvinformatics` through a
`gradle-verification` TXT record on `marvinformatics.com`, whose DNS is on Cloudflare (name.com
is only the registrar).

Open item: `main` keeps the released `X.Y.Z-SNAPSHOT` after a release; the snapshot version is
not bumped yet.
