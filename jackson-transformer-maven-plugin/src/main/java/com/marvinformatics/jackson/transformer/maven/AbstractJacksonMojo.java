package com.marvinformatics.jackson.transformer.maven;

import com.marvinformatics.jackson.transformer.BuildContext;
import com.marvinformatics.jackson.transformer.BuildLog.Level;
import com.marvinformatics.jackson.transformer.BuildToolFacade;
import com.marvinformatics.jackson.transformer.ClasspathEntry;
import com.marvinformatics.jackson.transformer.ClasspathSwap;
import com.marvinformatics.jackson.transformer.DirectionDetector.Coordinate;
import com.marvinformatics.jackson.transformer.TargetJackson;
import com.marvinformatics.jackson.transformer.TransformSettings;
import com.marvinformatics.jackson.transformer.TransformationFailedException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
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
import org.eclipse.aether.resolution.ArtifactResult;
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
  @Parameter(
      property = "jackson-transformer.failOnLinkError",
      defaultValue = TransformSettings.DEFAULT_FAIL_ON_LINK_ERROR)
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

  @Override
  public final void execute() throws MojoExecutionException, MojoFailureException {
    try {
      executeGoal();
    } catch (TransformationFailedException e) {
      throw new MojoFailureException(e.getMessage(), e);
    }
  }

  abstract void executeGoal() throws MojoExecutionException, MojoFailureException;

  BuildToolFacade createBuildToolFacade(TransformSettings.Builder goalSettingsBuilder) {
    var dependencies =
        project.getArtifacts().stream()
            .filter(a -> !Artifact.SCOPE_TEST.equals(a.getScope()))
            .map(AbstractJacksonMojo::toCoordinate)
            .toList();
    var buildContext =
        BuildContext.of("failOnLinkError=false", this::log)
            .withDependencies(dependencies)
            .withLogRelativeDirectory(project.getBasedir().toPath());
    return new BuildToolFacade(
        goalSettingsBuilder
            .targetJackson(to)
            .targetJacksonVersion(jacksonVersion)
            .excludes(excludes)
            .jackson2Defaults(jackson2Defaults)
            .failOnLinkError(failOnLinkError)
            .skipAll(skip)
            .skipWithoutJackson(skipWithoutJackson)
            .build(),
        buildContext);
  }

  ClasspathSwap createClasspathSwap(TargetJackson target, Collection<Artifact> artifacts) {
    var projectEntries =
        artifacts.stream()
            .map(
                a ->
                    ClasspathEntry.of(
                        toCoordinate(a), a.getFile() == null ? null : a.getFile().toPath()))
            .toList();
    return new ClasspathSwap(target.direction(), projectEntries);
  }

  List<ClasspathEntry> resolveTargetJacksonEntries(ClasspathSwap swap, TargetJackson target)
      throws MojoExecutionException {
    return resolve(
        swap.targetModules().stream().map(m -> m + ":" + target.jacksonVersion()).toList());
  }

  List<ClasspathEntry> resolve(List<String> coordinates) throws MojoExecutionException {
    var collect = new CollectRequest();
    collect.setRepositories(remoteRepositories);
    for (var coordinate : coordinates) {
      collect.addDependency(new Dependency(new DefaultArtifact(coordinate), JavaScopes.RUNTIME));
    }
    try {
      return repositorySystem
          .resolveDependencies(repositorySession, new DependencyRequest(collect, null))
          .getArtifactResults()
          .stream()
          .map(ArtifactResult::getArtifact)
          .map(
              a ->
                  ClasspathEntry.of(
                      new Coordinate(a.getGroupId(), a.getArtifactId(), a.getVersion()),
                      a.getFile().toPath()))
          .toList();
    } catch (DependencyResolutionException e) {
      throw new MojoExecutionException("Cannot resolve " + coordinates, e);
    }
  }

  private static Coordinate toCoordinate(Artifact artifact) {
    return new Coordinate(artifact.getGroupId(), artifact.getArtifactId(), artifact.getVersion());
  }

  private void log(Level level, String message) {
    switch (level) {
      case WARN -> getLog().warn(message);
      case ERROR -> getLog().error(message);
      default -> getLog().info(message);
    }
  }
}
