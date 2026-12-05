package com.marvinformatics.jackson.transformer.gradle;

import com.marvinformatics.jackson.transformer.BuildContext;
import com.marvinformatics.jackson.transformer.BuildLog.Level;
import com.marvinformatics.jackson.transformer.BuildToolFacade;
import com.marvinformatics.jackson.transformer.Direction;
import com.marvinformatics.jackson.transformer.TargetJackson;
import com.marvinformatics.jackson.transformer.TransformSettings;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.work.DisableCachingByDefault;

@DisableCachingByDefault(because = "Abstract base type")
public abstract class AbstractJacksonTransformTask extends DefaultTask {

  @Input
  public abstract Property<String> getTo();

  @Input
  public abstract ListProperty<String> getExcludes();

  @Input
  public abstract Property<Boolean> getJackson2Defaults();

  @Input
  public abstract Property<Boolean> getFailOnLinkError();

  /// The target Jackson plus whatever else the link check should resolve against.
  @Classpath
  public abstract ConfigurableFileCollection getLinkClasspath();

  void transform(Path input, Path output, List<Path> extraClasspath) {
    var classpath = new ArrayList<Path>(extraClasspath);
    getLinkClasspath().getFiles().forEach(f -> classpath.add(f.toPath()));
    var settings =
        TransformSettings.builder()
            .targetJackson(getTo().get())
            .excludes(getExcludes().get())
            .jackson2Defaults(getJackson2Defaults().get())
            .failOnLinkError(getFailOnLinkError().get())
            .build();
    var buildContext =
        BuildContext.of("failOnLinkError = false", this::log)
            .withLogRelativeDirectory(input.getParent());
    new BuildToolFacade(settings, buildContext)
        .bind(TargetJackson.of(Direction.of(settings.targetJackson()), null, null))
        .transform(input, output, classpath);
  }

  private void log(Level level, String message) {
    switch (level) {
      case CLEAN_LINK_REPORT -> getLogger().info(message);
      case INFO -> getLogger().lifecycle(message);
      case LINK_REPORT_WARNINGS, WARN -> getLogger().warn(message);
      case ERROR -> getLogger().error(message);
    }
  }
}
