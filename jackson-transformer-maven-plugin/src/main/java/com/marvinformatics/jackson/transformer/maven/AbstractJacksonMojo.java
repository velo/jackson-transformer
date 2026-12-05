package com.marvinformatics.jackson.transformer.maven;

import com.marvinformatics.jackson.transformer.Direction;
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
import org.apache.maven.artifact.Artifact;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Component;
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

  /// Target Jackson major version: `3` or `2`.
  @Parameter(property = "jackson-transformer.to", defaultValue = "3")
  String to;

  /// Target Jackson version; defaults to the version this plugin was tested with.
  @Parameter(property = "jackson-transformer.jacksonVersion")
  String jacksonVersion;

  /// Class name globs (`**` spans packages) whose link errors only warn.
  @Parameter List<String> excludes = new ArrayList<>();

  /// Rewrite `new ObjectMapper()` to `JsonMapper.builderWithJackson2Defaults().build()`.
  @Parameter(property = "jackson-transformer.jackson2Defaults", defaultValue = "false")
  boolean jackson2Defaults;

  /// Fail the build when the link check finds an error.
  @Parameter(property = "jackson-transformer.failOnLinkError", defaultValue = "true")
  boolean failOnLinkError;

  @Parameter(property = "jackson-transformer.skip", defaultValue = "false")
  boolean skip;

  @Parameter(defaultValue = "${project}", readonly = true, required = true)
  MavenProject project;

  @Parameter(defaultValue = "${repositorySystemSession}", readonly = true, required = true)
  RepositorySystemSession repositorySession;

  @Parameter(
      defaultValue = "${project.remoteProjectRepositories}",
      readonly = true,
      required = true)
  List<RemoteRepository> remoteRepositories;

  @Component RepositorySystem repositorySystem;

  Direction direction() {
    return Direction.of(to);
  }

  String targetVersion() {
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

  /// The given dependencies with every source-major Jackson artifact replaced by its target-major
  /// counterpart, target artifacts first so their versions win.
  List<Path> targetClasspath(Collection<Artifact> artifacts) throws MojoExecutionException {
    var replacements = new LinkedHashSet<String>();
    replacements.add(JacksonArtifacts.databind(direction()));
    var kept = new ArrayList<Artifact>();
    for (var artifact : artifacts) {
      var swap =
          JacksonArtifacts.swap(direction(), artifact.getGroupId(), artifact.getArtifactId());
      if (swap instanceof JacksonArtifacts.Swap.Replace replace) {
        replacements.add(replace.groupId() + ":" + replace.artifactId());
      } else if (swap instanceof JacksonArtifacts.Swap.Keep && artifact.getFile() != null) {
        kept.add(artifact);
      }
    }
    var resolved = resolve(replacements.stream().map(ga -> ga + ":" + targetVersion()).toList());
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
