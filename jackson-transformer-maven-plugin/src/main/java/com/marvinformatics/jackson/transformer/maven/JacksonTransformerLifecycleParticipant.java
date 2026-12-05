package com.marvinformatics.jackson.transformer.maven;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Properties;
import javax.inject.Named;
import javax.inject.Singleton;
import org.apache.maven.AbstractMavenLifecycleParticipant;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;

/// Binds `transform` to `package` and `test` to `verify` in every jar module, when the plugin is
/// loaded as a core or build extension; modules without Jackson are skipped when the goals run.
@Named("jackson-transformer")
@Singleton
public class JacksonTransformerLifecycleParticipant extends AbstractMavenLifecycleParticipant {

  static final String SKIP = "jackson-transformer.skip";

  @Override
  public void afterProjectsRead(MavenSession session) {
    var coordinates = coordinates();
    for (var project : session.getProjects()) {
      if ("jar".equals(project.getPackaging()) && !skipped(session, project)) {
        bind(project, coordinates);
      }
    }
  }

  static void bind(MavenProject project, Properties coordinates) {
    var key =
        coordinates.getProperty("plugin.groupId")
            + ":"
            + coordinates.getProperty("plugin.artifactId");
    var plugin = project.getBuild().getPluginsAsMap().get(key);
    if (plugin == null) {
      plugin = new Plugin();
      plugin.setGroupId(coordinates.getProperty("plugin.groupId"));
      plugin.setArtifactId(coordinates.getProperty("plugin.artifactId"));
      plugin.setVersion(coordinates.getProperty("plugin.version"));
      project.getBuild().addPlugin(plugin);
    } else if (!plugin.getExecutions().isEmpty()) {
      return;
    }
    var pluginConfiguration = (Xpp3Dom) plugin.getConfiguration();
    plugin.addExecution(execution("transform", "package", pluginConfiguration));
    plugin.addExecution(execution("test", "verify", pluginConfiguration));
  }

  /// Maven merged the plugin's `<configuration>` into its executions before this runs, so merge it
  // here.
  private static PluginExecution execution(String goal, String phase, Xpp3Dom pluginConfiguration) {
    var execution = new PluginExecution();
    execution.setId("jackson-transformer-" + goal);
    execution.setPhase(phase);
    execution.addGoal(goal);
    var configuration = new Xpp3Dom("configuration");
    var skipWithoutJackson = new Xpp3Dom("skipWithoutJackson");
    skipWithoutJackson.setValue("true");
    configuration.addChild(skipWithoutJackson);
    execution.setConfiguration(
        pluginConfiguration == null
            ? configuration
            : Xpp3Dom.mergeXpp3Dom(configuration, new Xpp3Dom(pluginConfiguration)));
    return execution;
  }

  private static boolean skipped(MavenSession session, MavenProject project) {
    var value =
        session
            .getUserProperties()
            .getProperty(SKIP, project.getProperties().getProperty(SKIP, "false"));
    return Boolean.parseBoolean(value);
  }

  static Properties coordinates() {
    try (var in =
        JacksonTransformerLifecycleParticipant.class.getResourceAsStream("defaults.properties")) {
      var properties = new Properties();
      properties.load(in);
      return properties;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
