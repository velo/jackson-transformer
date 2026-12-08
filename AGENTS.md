# AGENTS.md

Guidance for coding agents working on this repository.

This project helps a library ship classes for both Jackson major versions. It does this without
maintaining two code bases. It publishes its normal jar and a classifier jar for the other major
version.

Jackson 3 is more than just a package rename. Because of this, the transformer renames things,
applies call-site rules, and then link-checks the result. The acceptance fixtures show what happens
if you only rename things: a Jackson 2 `ObjectNode` subclass with its own `@JsonDeserialize` will
read as empty under Jackson 3 without showing any errors.

## Layout

- `jackson-transformer-core`: the engine (`JacksonTransformer`), the mapping table
  `src/main/resources/com/marvinformatics/jackson/transformer/jackson-2-3.mappings`, the call-site
  rewriter, the link checker, and the orchestration every integration shares
  (`BuildToolFacade`, fed a `TransformSettings` and a `BuildContext`).
- `jackson-transformer-cli`: shaded executable jar (picocli); bundles Jackson 2 and 3 core,
  databind and annotations as the default link-check classpath.
- `jackson-transformer-junit-runner`: tiny JUnit Platform launcher main the Maven `test` goal forks.
- `jackson-transformer-maven-plugin`: `transform` and `test` goals, plus
  `JacksonTransformerLifecycleParticipant`, which binds them when the plugin is loaded as a core or
  build extension; invoker ITs in `src/it`.
- `jackson-transformer-ant`: `antlib:com.marvinformatics.jackson.transformer.ant` (`transform`,
  `test`); its test runs an offline Ivy build (`src/test/resources/ivy-sample`) against the local
  Maven repository.
- `jackson-transformer-fixture`: a small library written only against Jackson 2. It contains:
  - An `ObjectNode` config with its own deserializer.
  - A mapper that changes after it is built.
  - `URL` reads.
  - Tree iterators.
  - One `setVisibility` call that the transformer cannot express.
- `jackson-transformer-acceptance`: This module transforms the fixture jar. It checks two things:
  1. It makes sure plain Jackson 3 reads what the original jar only read under Jackson 2.
  2. It makes sure the link check reports exactly the unsupported call.

  Neither module is installed or published.
- `jackson-transformer-gradle-plugin`: a separate Gradle build using Kotlin DSL. It compiles the
  core's sources into the plugin jar, so the published plugin depends on ASM only. The project
  plugin is `com.marvinformatics.jackson-transformer`, the settings plugin is
  `com.marvinformatics.jackson-transformer.settings`, and TestKit tests are in `src/functionalTest`.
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
scripts/maven-its.sh ci/maven-3.8 ci/maven-3.9 ci/maven-3.10 ci/maven-4  # invoker ITs per Maven, via mvnw
```

The script needs `./mvnw install` first.

Docs, without npm or a local Python (after `./mvnw install -DskipTests`):

```shell
docker run --rm -u "$(id -u):$(id -g)" -e HOME=/tmp -v "$PWD":/work -w /work python:3.13-slim \
  sh -c 'pip install -q --user -r docs/requirements.txt && python -m mkdocs build --strict --site-dir target/site'
```

The Gradle build needs no Maven install; it reads its version and the Jackson and ASM versions
from the root `pom.xml`.

CI (`.github/workflows/build.yml`): The `warm-up` job fills four caches.
`.github/actions/setup-build` restores them in every job. These caches are for the Maven and Gradle
wrapper distributions, the Maven dependencies, and the Gradle dependencies (`gradle: 'true'` adds
the Gradle ones). If a cache is missing, it runs unit tests once to cache the Surefire provider.

Next, `test`, `maven-its (3.9|3.10|4)`, `gradle`, and `docs` run at the same time in offline mode.

The jobs depend on each other like this:
* The aggregate `build` job needs `test`, `maven-its`, and `gradle`.
* The `deploy` and `publish-docs` jobs need `build` and `docs`.

Every Maven or Gradle call is its own step. This makes it easy to see which call failed. The command
`scripts/ci-reference-docs.sh collect` only copies the javadoc that was built in previous steps. The
`docs` job uploads that javadoc, and `publish-docs` downloads it instead of building again.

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
- The core orchestrates, and integrations adapt. Every decision two integrations would share lives
  in the core: direction, skips, defaults, classifier, classpath swap, link-check verdict and
  message, and the forked test command. An integration reads its options into `TransformSettings`
  (and `TestSettings`) and puts what its tool resolves into a `BuildContext`. `BuildToolFacade`
  returns an empty `Optional` when the goal skips, or a `TargetedTransformation` to run. A failure
  is a `TransformationFailedException`, which each integration turns into its own build failure.
  Defaults live only in `TransformSettings`.
- We do not shade or relocate anything in the Maven plugin, Gradle plugin or Ant tasks. ASM and the
  core's other dependencies stay ordinary dependencies. A version conflict is fixed by overriding
  them (see "ASM version" in `docs/gradle.md`). Only the CLI's executable jar is shaded, and it is
  not relocated.
- Convention over configuration: the direction comes from `DirectionDetector`, by the major
  version of the resolved `jackson-core`/`jackson-databind` (plugins, Ant) or the input's class
  references (CLI, Ant fallback); every setting is an override. Both majors fail with a message
  naming the explicit setting; neither fails too, except in the Maven extension and the Gradle
  settings plugin, which skip the module. Each integration keeps a test per direction.
- Feature parity: every user-facing feature lands in all integrations (Maven plugin and extension,
  Gradle project and settings plugin, Ant/Ivy, CLI) and in the docs in the same change.
- The docs and examples first show the plugin declared in the pom with
  `<extensions>true</extensions>`. If you do not want to change your pom, use
  `.mvn/extensions.xml` instead.
- Maven support:
  * The plugin compiles against the Maven API in `maven.version`. This version might change.
  * It declares at least Maven 3.8.1 (set in `<prerequisites>`, which becomes
    `requiredMavenVersion`).
  * The lifecycle participant is registered in `META-INF/plexus/components.xml`, not with
    `@Named`: the Sisu in Maven 3.8 cannot read Java 17 class files and silently skips them.
  * The `maven-its` CI matrix runs the invoker ITs on:
    * The 3.8 floor (Maven 3.8.8 is what the Flink operator image builds with).
    * The latest 3.9 version.
    * The latest 3.x version.
    * The latest 4.x version.
  * Each version is the `maven.version` property of a tiny `ci/maven-*/pom.xml`, outside the
    reactor. Dependabot bumps it.
  * The script `scripts/maven-its.sh` runs that version using a copy of `mvnw`.
  * The build's own wrapper stays below version 3.10, because 3.10 breaks the Central bundle.
- Commits: `git commit -s -S -m "<single line>"`, no co-author or tool attribution.
- Do not commit, push, release, or change repository settings unless the user asks for it in
  that prompt. `main` is protected. It requires `build` and `docs` checks to pass. Admins can
  bypass these rules. All changes must go through a pull request.

## Releasing

Run the full Maven, Gradle, and docs builds locally before a release, and check that the `main`
build of the commit you tag passed (`gh run list -b main -e push -L 1`); the release's `deploy` job
refuses to run otherwise. You cannot undo a release.
Once a version is on Central, you cannot replace it. If a release fails and nothing was published,
you can try again. To do this, delete the release and its tag using `gh release delete
--cleanup-tag`, then create it again. Docs for the version are published on every release. They are
never skipped.

Publishing a GitHub release `vX.Y.Z` sets the Maven version, deploys to Maven Central (`release`
profile: sources, javadoc, GPG, `central-publishing-maven-plugin`) and publishes the Gradle plugin.
Pushes to `main` deploy snapshots. Secrets: `GPG_PRIVATE_KEY`, `MAVEN_SETTINGS_SERVER_CENTRAL`,
`GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET`.

The `docs` job builds the site using `--strict` every time it runs. The `publish-docs` job publishes
the site to the `gh-pages` branch using `mike`. It publishes `dev` when you push to `main`. When you
make a release, it publishes `<version>` and the `latest` alias (which is the default).

The Gradle Plugin Portal verifies plugin IDs under `com.marvinformatics`. It does this by looking
for a `gradle-verification` TXT record on `marvinformatics.com`. The DNS for this domain is on
Cloudflare. (name.com is only the registrar).

The `main` branch always stays on version `1.0-SNAPSHOT`. Nothing bumps it. When you make a release,
the version number comes from the tag. This tag must be a semantic version (like `vX.Y.Z` or
`vX.Y.Z-prerelease`) on a commit of `main`. If the tag is formatted differently, or points
elsewhere, the workflow rejects it before it builds.

## Dependabot

Every version Dependabot bumps lives where Dependabot can see it. Maven plugin and dependency
versions are in the `<artifactId>.version` properties in the root `pom.xml`. Gradle plugin versions
are in `jackson-transformer-gradle-plugin/build.gradle.kts` and its wrapper. Actions are pinned by
SHA in `.github/workflows`. Docs tooling is in `docs/requirements.in`, compiled with hashes into
`docs/requirements.txt`. The Maven versions the ITs run on are in `ci/maven-*/pom.xml`. Keep a
hand-written version there.

`auto-merge-dependabot.yml` approves every Dependabot PR. It then queues a squash merge that waits
for the required checks to pass. A human merges GitHub Actions bumps.
