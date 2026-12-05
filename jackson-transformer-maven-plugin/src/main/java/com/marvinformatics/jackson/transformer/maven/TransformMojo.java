package com.marvinformatics.jackson.transformer.maven;

import com.marvinformatics.jackson.transformer.JacksonTransformation.Goal;
import com.marvinformatics.jackson.transformer.TransformSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.inject.Inject;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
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

  @Inject MavenProjectHelper projectHelper;

  @Override
  public void execute() throws MojoExecutionException, MojoFailureException {
    var target = target(Goal.TRANSFORM, TransformSettings.builder().classifier(classifier));
    if (target.isEmpty()) {
      return;
    }
    var main = project.getArtifact().getFile();
    if (main == null || !main.isFile()) {
      throw new MojoExecutionException(
          "No main jar to transform; bind the transform goal after the package phase's jar");
    }
    var output =
        Path.of(project.getBuild().getDirectory())
            .resolve(project.getBuild().getFinalName() + "-" + target.get().classifier() + ".jar");
    var classpath = swappedClasspath(target.get(), project.getArtifacts());
    transformation
        .transform(target.get().direction(), main.toPath(), output, classpath)
        .orThrow(MojoFailureException::new);
    if (Files.isRegularFile(output)) {
      projectHelper.attachArtifact(project, "jar", target.get().classifier(), output.toFile());
    }
  }
}
