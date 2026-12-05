package com.marvinformatics.jackson.transformer.gradle;

import com.marvinformatics.jackson.transformer.Direction;
import com.marvinformatics.jackson.transformer.JacksonTransformer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.work.DisableCachingByDefault;

/// Shared settings of the transform tasks.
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
    var result =
        JacksonTransformer.builder(Direction.of(getTo().get()))
            .classpath(classpath)
            .excludes(getExcludes().get())
            .jackson2Defaults(getJackson2Defaults().get())
            .build()
            .transform(input, output);
    getLogger().lifecycle(result.summary() + ": " + input.getFileName());
    result.notes().forEach(getLogger()::warn);
    var report = result.report();
    if (report.hasErrors()) {
      getLogger().error(report.format());
      if (getFailOnLinkError().get()) {
        throw new GradleException(
            "Link check failed with "
                + report.errors().size()
                + " error(s); fix them, add excludes, or set failOnLinkError = false");
      }
    } else if (!report.warnings().isEmpty()) {
      getLogger().warn(report.format());
    } else {
      getLogger().info(report.format());
    }
  }
}
