package com.marvinformatics.jackson.transformer.gradle;

import com.marvinformatics.jackson.transformer.DirectionDetector;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.initialization.Settings;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.SourceSet;

/// Applies `com.marvinformatics.jackson-transformer` to every Java project whose main classpath
/// has `jackson-core` or `jackson-databind`; `jackson-transformer.skip=true` opts a project out.
public class JacksonTransformerSettingsPlugin implements Plugin<Settings> {

  static final String SKIP = "jackson-transformer.skip";

  @Override
  public void apply(Settings settings) {
    settings
        .getGradle()
        .allprojects(
            project ->
                project
                    .getPluginManager()
                    .withPlugin("java", java -> project.afterEvaluate(this::applyWhenJackson)));
  }

  private void applyWhenJackson(Project project) {
    if (project.getPlugins().hasPlugin(JacksonTransformerPlugin.class)
        || Boolean.parseBoolean(String.valueOf(project.findProperty(SKIP)))) {
      return;
    }
    var main =
        project
            .getExtensions()
            .getByType(JavaPluginExtension.class)
            .getSourceSets()
            .getByName(SourceSet.MAIN_SOURCE_SET_NAME);
    var configurations = project.getConfigurations();
    var coordinates =
        JacksonTransformerPlugin.coordinates(
            configurations
                .getByName(main.getCompileClasspathConfigurationName())
                .getIncoming()
                .getResolutionResult()
                .getRoot(),
            configurations
                .getByName(main.getRuntimeClasspathConfigurationName())
                .getIncoming()
                .getResolutionResult()
                .getRoot());
    if (DirectionDetector.findFromDependencies(coordinates).isPresent()) {
      project.getPluginManager().apply(JacksonTransformerPlugin.class);
    }
  }
}
