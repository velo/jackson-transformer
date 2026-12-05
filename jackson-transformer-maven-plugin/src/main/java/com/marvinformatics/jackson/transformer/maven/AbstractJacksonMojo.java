package com.marvinformatics.jackson.transformer.maven;

import com.marvinformatics.jackson.transformer.Direction;
import com.marvinformatics.jackson.transformer.DirectionDetector;
import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import com.marvinformatics.jackson.transformer.DirectionDetector.DirectionDetectionException;
import com.marvinformatics.jackson.transformer.JacksonArtifacts;
import com.marvinformatics.jackson.transformer.JacksonTransformer;
import com.marvinformatics.jackson.transformer.TransformResult;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import javax.inject.Inject;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.collection.CollectRequest;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.resolution.DependencyRequest;
import org.eclipse.aether.resolution.DependencyResolutionException;
import org.eclipse.aether.util.artifact.JavaScopes;

abstract class AbstractJacksonMojo extends AbstractMojo {

  /**
   * Target Jackson major version, `3` or `2`; detected from the project's dependencies when unset.
   */
  @Parameter(property = "jackson-transformer.to")
  String to;

  /** Target Jackson version; defaults to the version this plugin was tested with. */
  @Parameter(property = "jackson-transformer.jacksonVersion")
  String jacksonVersion;

  /**
   * Class name globs (`**` spans packages, `.` or `/` separates them) whose link errors only warn;
   * comma-separated as a user property.
   */
  @Parameter(property = "jackson-transformer.excludes")
  List<String> excludes = new ArrayList<>();

  /** Rewrite `new ObjectMapper()` to `JsonMapper.builderWithJackson2Defaults().build()`. */
  @Parameter(property = "jackson-transformer.jackson2Defaults", defaultValue = "false")
  boolean jackson2Defaults;

  /** Fail the build when the link check finds an error. */
  @Parameter(property = "jackson-transformer.failOnLinkError", defaultValue = "true")
  boolean failOnLinkError;

  /** Skip this goal. */
  @Parameter(property = "jackson-transformer.skip", defaultValue = "false")
  boolean skip;

  /** Skip quietly, instead of failing, when the project uses no Jackson; set by the extension. */
  @Parameter(defaultValue = "false")
  boolean skipWithoutJackson;

  @Parameter(defaultValue = "${project}", readonly = true, required = true)
  MavenProject project;

  @Parameter(defaultValue = "${repositorySystemSession}", readonly = true, required = true)
  RepositorySystemSession repositorySession;

  @Parameter(
      defaultValue = "${project.remoteProjectRepositories}",
      readonly = true,
      required = true)
  List<RemoteRepository> remoteRepositories;

  @Inject RepositorySystem repositorySystem;

  private Direction direction;

  /// The configured target, or the other major of the Jackson the project's non-test dependencies
  /// use.
  Direction direction() throws MojoFailureException {
    if (direction == null) {
      if (to != null && !to.isBlank()) {
        direction = Direction.of(to);
      } else {
        var coordinates =
            project.getArtifacts().stream()
                .filter(a -> !Artifact.SCOPE_TEST.equals(a.getScope()))
                .map(a -> new Coordinate(a.getGroupId(), a.getArtifactId(), a.getVersion()))
                .toList();
        try {
          direction =
              skipWithoutJackson
                  ? DirectionDetector.findFromDependencies(coordinates).orElse(null)
                  : DirectionDetector.fromDependencies(coordinates);
        } catch (DirectionDetectionException e) {
          throw new MojoFailureException(e.getMessage(), e);
        }
        if (direction == null) {
          return null;
        }
        getLog().info("Detected target: " + direction.defaultClassifier());
      }
    }
    return direction;
  }

  /// True when the extension bound this goal to a project without Jackson.
  boolean noJackson() throws MojoFailureException {
    if (direction() == null) {
      getLog().info("No jackson-core or jackson-databind dependency; skipping");
      return true;
    }
    return false;
  }

  String targetVersion() throws MojoFailureException {
    if (jacksonVersion != null && !jacksonVersion.isBlank()) {
      return jacksonVersion;
    }
    try (var in = getClass().getResourceAsStream("defaults.properties")) {
      var defaults = new Properties();
      defaults.load(in);
      return defaults.getProperty(
          direction() == Direction.TO_JACKSON_3 ? "jackson3.version" : "jackson2.version");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /// The given dependencies with each source-major Jackson artifact swapped for its counterpart.
  List<Path> swappedClasspath(Collection<Artifact> artifacts)
      throws MojoExecutionException, MojoFailureException {
    return targetClasspath(artifacts, false);
  }

  /// The target-major counterparts ahead of the given dependencies, which keep their source-major
  /// Jackson for test libraries that still need it.
  List<Path> combineTargetAndSourceClasspaths(Collection<Artifact> artifacts)
      throws MojoExecutionException, MojoFailureException {
    return targetClasspath(artifacts, true);
  }

  private List<Path> targetClasspath(Collection<Artifact> artifacts, boolean keepSource)
      throws MojoExecutionException, MojoFailureException {
    var counterparts =
        JacksonArtifacts.counterparts(
            direction(),
            artifacts.stream()
                .map(a -> new Coordinate(a.getGroupId(), a.getArtifactId(), a.getVersion()))
                .toList());
    var kept = new ArrayList<Artifact>();
    for (var artifact : artifacts) {
      var swap =
          JacksonArtifacts.swap(direction(), artifact.getGroupId(), artifact.getArtifactId());
      if ((keepSource || swap instanceof JacksonArtifacts.Swap.Keep)
          && artifact.getFile() != null) {
        kept.add(artifact);
      }
    }
    var version = targetVersion();
    var resolved = resolve(counterparts.stream().map(ga -> ga + ":" + version).toList());
    var byKey = new LinkedHashMap<String, Path>();
    resolved.forEach(byKey::putIfAbsent);
    kept.forEach(
        a -> byKey.putIfAbsent(a.getGroupId() + ":" + a.getArtifactId(), a.getFile().toPath()));
    return List.copyOf(byKey.values());
  }

  /// Resolves `groupId:artifactId:version` coordinates with their runtime dependencies, keyed by
  /// `groupId:artifactId`.
  LinkedHashMap<String, Path> resolve(List<String> coordinates) throws MojoExecutionException {
    var collect = new CollectRequest();
    collect.setRepositories(remoteRepositories);
    for (var coordinate : coordinates) {
      collect.addDependency(new Dependency(new DefaultArtifact(coordinate), JavaScopes.RUNTIME));
    }
    try {
      var result =
          repositorySystem.resolveDependencies(
              repositorySession, new DependencyRequest(collect, null));
      var paths = new LinkedHashMap<String, Path>();
      for (var artifactResult : result.getArtifactResults()) {
        var artifact = artifactResult.getArtifact();
        paths.put(
            artifact.getGroupId() + ":" + artifact.getArtifactId(), artifact.getFile().toPath());
      }
      return paths;
    } catch (DependencyResolutionException e) {
      throw new MojoExecutionException("Cannot resolve " + coordinates, e);
    }
  }

  TransformResult transform(Path input, Path output, List<Path> classpath)
      throws MojoFailureException {
    var result =
        JacksonTransformer.builder(direction())
            .classpath(classpath)
            .excludes(excludes)
            .jackson2Defaults(jackson2Defaults)
            .build()
            .transform(input, output);
    getLog().info(result.summary() + ": " + project.getBasedir().toPath().relativize(input));
    result.notes().forEach(n -> getLog().warn(n));
    var report = result.report();
    if (report.hasErrors()) {
      report.format().lines().forEach(l -> getLog().error(l));
      if (failOnLinkError) {
        throw new MojoFailureException(
            "Link check failed with "
                + report.errors().size()
                + " error(s); fix them, add excludes, or set failOnLinkError=false");
      }
    } else {
      report.format().lines().forEach(l -> getLog().info(l));
    }
    return result;
  }

  static Set<String> paths(Collection<Path> paths) {
    var result = new LinkedHashSet<String>();
    paths.forEach(p -> result.add(p.toString()));
    return result;
  }

  static String joined(Collection<Path> paths) {
    return String.join(File.pathSeparator, paths(paths));
  }
}
