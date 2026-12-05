package com.marvinformatics.jackson.transformer.gradle;

import com.marvinformatics.jackson.transformer.Direction;
import com.marvinformatics.jackson.transformer.DirectionDetector;
import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import com.marvinformatics.jackson.transformer.JacksonArtifacts;
import com.marvinformatics.jackson.transformer.JacksonArtifacts.Swap;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.Dependency;
import org.gradle.api.artifacts.component.ModuleComponentSelector;
import org.gradle.api.artifacts.result.ResolvedComponentResult;
import org.gradle.api.artifacts.result.ResolvedDependencyResult;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.provider.Provider;
import org.gradle.api.publish.PublishingExtension;
import org.gradle.api.publish.maven.MavenPublication;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.bundling.Jar;
import org.gradle.api.tasks.testing.Test;
import org.gradle.language.base.plugins.LifecycleBasePlugin;

/// Adds `jacksonTransformJar`, which builds the classifier jar, and `jacksonTest`, which runs the
/// project's own tests against transformed classes and the target Jackson; the target is the other
/// major of the Jackson the project uses unless `jacksonTransformer.to` says otherwise.
public class JacksonTransformerPlugin implements Plugin<Project> {

  static final String GROUP = "jackson transformer";

  @Override
  public void apply(Project project) {
    var extension =
        project.getExtensions().create("jacksonTransformer", JacksonTransformerExtension.class);
    extension
        .getExcludes()
        .convention(
            project
                .getProviders()
                .gradleProperty("jackson-transformer.excludes")
                .map(value -> Arrays.stream(value.split(",")).map(String::strip).filter(e -> !e.isEmpty()).toList())
                .orElse(List.of()));
    extension.getJackson2Defaults().convention(false);
    extension.getFailOnLinkError().convention(true);
    extension.getJacksonVersion().convention(extension.getTo().map(JacksonTransformerPlugin::defaultVersion));
    extension
        .getClassifier()
        .convention(extension.getTo().map(to -> Direction.of(to).defaultClassifier()));
    project.getPlugins().withType(JavaPlugin.class, java -> configure(project, extension));
  }

  private static void configure(Project project, JacksonTransformerExtension extension) {
    var sourceSets = project.getExtensions().getByType(JavaPluginExtension.class).getSourceSets();
    var main = sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME);
    var test = sourceSets.getByName(SourceSet.TEST_SOURCE_SET_NAME);
    var configurations = project.getConfigurations();
    extension
        .getTo()
        .convention(
            root(configurations.getByName(main.getCompileClasspathConfigurationName()))
                .zip(
                    root(configurations.getByName(main.getRuntimeClasspathConfigurationName())),
                    JacksonTransformerPlugin::detect));
    var runtime =
        swapped(project, extension, "jacksonTransformerRuntimeClasspath", main.getRuntimeClasspathConfigurationName());
    var testRuntime =
        added(project, extension, "jacksonTransformerTestRuntimeClasspath", test.getRuntimeClasspathConfigurationName());
    var work = project.getLayout().getBuildDirectory().dir(extension.getClassifier().map(c -> "jackson-transformer/" + c));

    var jar = project.getTasks().named(JavaPlugin.JAR_TASK_NAME, Jar.class);
    var transformJar =
        project
            .getTasks()
            .register(
                "jacksonTransformJar",
                JacksonTransformJar.class,
                task -> {
                  configure(task, extension);
                  task.setDescription("Builds the jar for the other Jackson major version.");
                  task.getInputJar().set(jar.flatMap(Jar::getArchiveFile));
                  task.getOutputJar()
                      .set(
                          jar.flatMap(
                              j ->
                                  j.getDestinationDirectory()
                                      .file(
                                          j.getArchiveBaseName()
                                              .zip(j.getArchiveVersion().orElse(""), JacksonTransformerPlugin::versioned)
                                              .zip(extension.getClassifier(), (name, c) -> name + "-" + c + ".jar"))));
                  task.getLinkClasspath().from(runtime);
                });
    project.getTasks().named(LifecycleBasePlugin.ASSEMBLE_TASK_NAME, t -> t.dependsOn(transformJar));

    var transformClasses =
        project
            .getTasks()
            .register(
                "jacksonTransformClasses",
                JacksonTransformClasses.class,
                task -> {
                  configure(task, extension);
                  task.getClassesDirs().from(main.getOutput());
                  task.getOutputDirectory().set(work.map(d -> d.dir("classes")));
                  task.getLinkClasspath().from(runtime);
                });
    var transformTestClasses =
        project
            .getTasks()
            .register(
                "jacksonTransformTestClasses",
                JacksonTransformClasses.class,
                task -> {
                  configure(task, extension);
                  task.getClassesDirs().from(test.getOutput());
                  task.getOutputDirectory().set(work.map(d -> d.dir("test-classes")));
                  task.getLinkClasspath().from(transformClasses, testRuntime);
                });
    var jacksonTest =
        project
            .getTasks()
            .register(
                "jacksonTest",
                Test.class,
                task -> {
                  task.setGroup(LifecycleBasePlugin.VERIFICATION_GROUP);
                  task.setDescription("Runs the unit tests against the transformed classes.");
                  task.setTestClassesDirs(project.files(transformTestClasses));
                  task.setClasspath(
                      project.files(
                          transformTestClasses,
                          transformClasses,
                          testRuntime));
                  task.useJUnitPlatform();
                });
    project.getTasks().named(LifecycleBasePlugin.CHECK_TASK_NAME, t -> t.dependsOn(jacksonTest));

    project
        .getPlugins()
        .withId(
            "maven-publish",
            plugin ->
                project
                    .getExtensions()
                    .getByType(PublishingExtension.class)
                    .getPublications()
                    .withType(MavenPublication.class)
                    .configureEach(
                        publication ->
                            publication.artifact(
                                transformJar,
                                artifact -> artifact.setClassifier(extension.getClassifier().get()))));
  }

  private static String versioned(String baseName, String version) {
    return version.isEmpty() ? baseName : baseName + "-" + version;
  }

  private static void configure(AbstractJacksonTransformTask task, JacksonTransformerExtension extension) {
    task.setGroup(GROUP);
    task.getTo().set(extension.getTo());
    task.getExcludes().set(extension.getExcludes());
    task.getJackson2Defaults().set(extension.getJackson2Defaults());
    task.getFailOnLinkError().set(extension.getFailOnLinkError());
  }

  /// A copy of `source` with every Jackson artifact of the source major swapped for the target one.
  private static Configuration swapped(
      Project project, JacksonTransformerExtension extension, String name, String source) {
    var configuration = project.getConfigurations().create(name);
    configuration.setCanBeConsumed(false);
    configuration.extendsFrom(project.getConfigurations().getByName(source));
    configuration
        .getDependencies()
        .addLater(
            extension
                .getTo()
                .zip(extension.getJacksonVersion(), (to, version) -> JacksonArtifacts.databind(Direction.of(to)) + ":" + version)
                .map(project.getDependencies()::create));
    configuration
        .getResolutionStrategy()
        .getDependencySubstitution()
        .all(
            substitution -> {
              if (!(substitution.getRequested() instanceof ModuleComponentSelector requested)) {
                return;
              }
              var direction = Direction.of(extension.getTo().get());
              var swap = JacksonArtifacts.swap(direction, requested.getGroup(), requested.getModule());
              var version = extension.getJacksonVersion().get();
              if (swap instanceof Swap.Replace replace) {
                substitution.useTarget(replace.groupId() + ":" + replace.artifactId() + ":" + version);
              } else if (swap instanceof Swap.Drop) {
                substitution.useTarget(JacksonArtifacts.databind(direction) + ":" + version);
              }
            });
    return configuration;
  }

  /// A copy of `source` plus the target-major counterpart of every Jackson artifact it resolves;
  /// both majors stay, since other libraries on a test classpath may still need the source one.
  private static Configuration added(
      Project project, JacksonTransformerExtension extension, String name, String source) {
    var sourceConfiguration = project.getConfigurations().getByName(source);
    var configuration = project.getConfigurations().create(name);
    configuration.setCanBeConsumed(false);
    configuration.extendsFrom(sourceConfiguration);
    configuration
        .getDependencies()
        .addAllLater(
            root(sourceConfiguration)
                .zip(
                    extension.getTo().zip(extension.getJacksonVersion(), (to, version) -> to + ":" + version),
                    (root, target) -> {
                      var direction = Direction.of(target.substring(0, target.indexOf(':')));
                      var version = target.substring(target.indexOf(':') + 1);
                      var modules = new LinkedHashSet<String>();
                      modules.add(JacksonArtifacts.databind(direction));
                      for (var coordinate : coordinates(root)) {
                        if (JacksonArtifacts.swap(direction, coordinate.groupId(), coordinate.artifactId())
                            instanceof Swap.Replace replace) {
                          modules.add(replace.groupId() + ":" + replace.artifactId());
                        }
                      }
                      return modules.stream()
                          .map(module -> (Dependency) project.getDependencies().create(module + ":" + version))
                          .toList();
                    }));
    return configuration;
  }

  private static Provider<ResolvedComponentResult> root(Configuration configuration) {
    return configuration.getIncoming().getResolutionResult().getRootComponent();
  }

  /// `3` when the classpaths use Jackson 2, `2` when they use Jackson 3.
  static String detect(ResolvedComponentResult compile, ResolvedComponentResult runtime) {
    return DirectionDetector.fromDependencies(coordinates(compile, runtime)) == Direction.TO_JACKSON_3
        ? "3"
        : "2";
  }

  static Set<Coordinate> coordinates(ResolvedComponentResult... roots) {
    var modules = new LinkedHashSet<Coordinate>();
    var seen = new HashSet<ResolvedComponentResult>();
    var queue = new ArrayDeque<>(List.of(roots));
    while (!queue.isEmpty()) {
      var component = queue.poll();
      if (!seen.add(component)) {
        continue;
      }
      var module = component.getModuleVersion();
      if (module != null) {
        modules.add(new Coordinate(module.getGroup(), module.getName(), module.getVersion()));
      }
      for (var dependency : component.getDependencies()) {
        if (dependency instanceof ResolvedDependencyResult resolved) {
          queue.add(resolved.getSelected());
        }
      }
    }
    return modules;
  }

  static String defaultVersion(String to) {
    try (var in = JacksonTransformerPlugin.class.getResourceAsStream("defaults.properties")) {
      var defaults = new Properties();
      defaults.load(in);
      return defaults.getProperty(
          Direction.of(to) == Direction.TO_JACKSON_3 ? "jackson3.version" : "jackson2.version");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
