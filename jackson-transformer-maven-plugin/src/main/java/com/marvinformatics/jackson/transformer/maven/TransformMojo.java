package com.marvinformatics.jackson.transformer.maven;

import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProjectHelper;

/** Transforms the project's main jar and attaches the result under a classifier. */
@Mojo(
    name = "transform",
    defaultPhase = LifecyclePhase.PACKAGE,
    requiresDependencyResolution = ResolutionScope.RUNTIME,
    threadSafe = true)
public class TransformMojo extends AbstractJacksonMojo {

  /** Classifier of the attached jar; defaults to `jackson3` or `jackson2`. */
  @Parameter(property = "jackson-transformer.classifier")
  String classifier;

  @Component MavenProjectHelper projectHelper;

  @Override
  public void execute() throws MojoExecutionException, MojoFailureException {
    if (skip) {
      getLog().info("Skipping Jackson transformation");
      return;
    }
    if (noJackson()) {
      return;
    }
    var main = project.getArtifact().getFile();
    if (main == null || !main.isFile()) {
      throw new MojoExecutionException(
          "No main jar to transform; bind the transform goal after the package phase's jar");
    }
    var effectiveClassifier = classifier == null ? direction().defaultClassifier() : classifier;
    var output =
        Path.of(project.getBuild().getDirectory())
            .resolve(project.getBuild().getFinalName() + "-" + effectiveClassifier + ".jar");
    var classpath = targetClasspath(project.getArtifacts());
    transform(main.toPath(), output, classpath);
    if (Files.isRegularFile(output)) {
      projectHelper.attachArtifact(project, "jar", effectiveClassifier, output.toFile());
    }
  }
}
