package com.marvinformatics.jackson.transformer.gradle;

import java.util.List;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/// Transforms a jar into its other-Jackson-major variant.
@CacheableTask
public abstract class JacksonTransformJar extends AbstractJacksonTransformTask {

  @InputFile
  @PathSensitive(PathSensitivity.NONE)
  public abstract RegularFileProperty getInputJar();

  @OutputFile
  public abstract RegularFileProperty getOutputJar();

  @TaskAction
  void run() {
    transform(
        getInputJar().get().getAsFile().toPath(),
        getOutputJar().get().getAsFile().toPath(),
        List.of());
  }
}
