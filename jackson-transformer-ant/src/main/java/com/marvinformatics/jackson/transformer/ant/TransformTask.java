package com.marvinformatics.jackson.transformer.ant;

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
    transform(input, output, swappedClasspath(direction(input)));
  }
}
