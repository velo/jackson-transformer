package com.marvinformatics.jackson.transformer.gradle;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import javax.inject.Inject;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.FileSystemOperations;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/// Transforms class directories into one output directory.
@CacheableTask
public abstract class JacksonTransformClasses extends AbstractJacksonTransformTask {

  @InputFiles
  @PathSensitive(PathSensitivity.RELATIVE)
  public abstract ConfigurableFileCollection getClassesDirs();

  @OutputDirectory
  public abstract DirectoryProperty getOutputDirectory();

  @Inject
  protected abstract FileSystemOperations getFileSystemOperations();

  @TaskAction
  void run() throws IOException {
    var output = getOutputDirectory().get().getAsFile().toPath();
    getFileSystemOperations().delete(spec -> spec.delete(output.toFile()));
    Files.createDirectories(output);
    var directories =
        getClassesDirs().getFiles().stream().filter(File::isDirectory).map(File::toPath).toList();
    for (var directory : directories) {
      var siblings = directories.stream().filter(d -> !d.equals(directory)).toList();
      transform(directory, output, List.copyOf(siblings));
    }
  }

}
