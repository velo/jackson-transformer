package com.marvinformatics.jackson.transformer.ant;

import com.marvinformatics.jackson.transformer.ClasspathSwap;
import java.io.File;

/// Writes the other Jackson major's variant of a jar or class directory.
public class TransformTask extends AbstractJacksonTask {

  private File input;
  private File output;

  public void setInput(File input) {
    this.input = input;
  }

  public void setOutput(File output) {
    this.output = output;
  }

  @Override
  void executeTask() {
    if (input == null || output == null) {
      throw createBuildException("input and output are required");
    }
    var transformation = createBuildToolFacade(input).resolveTransformTarget().orElseThrow();
    var target = transformation.target();
    var linkClasspath =
        new ClasspathSwap(target.direction(), readProjectClasspath())
            .swapJacksonOnClasspath(requireTargetClasspathEntries(target));
    transformation.transform(input.toPath(), output.toPath(), linkClasspath);
  }
}
