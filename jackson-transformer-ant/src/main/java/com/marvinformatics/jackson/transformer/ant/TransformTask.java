package com.marvinformatics.jackson.transformer.ant;

import com.marvinformatics.jackson.transformer.ClasspathSwap;
import com.marvinformatics.jackson.transformer.JacksonTransformation.Goal;
import java.io.File;
import org.apache.tools.ant.BuildException;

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
  public void execute() {
    if (input == null || output == null) {
      throw new BuildException("input and output are required", getLocation());
    }
    var target = target(Goal.TRANSFORM, input, null).orElseThrow();
    var classpath = ClasspathSwap.swappedClasspath(target, projectEntries(), targets(target));
    transformation
        .transform(target.direction(), input.toPath(), output.toPath(), classpath)
        .orThrow(this::failure);
  }
}
