package com.marvinformatics.jackson.transformer.fixture;

public class Pipeline {

  private String name;

  private PipelineSpec spec;

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public PipelineSpec getSpec() {
    return spec;
  }

  public void setSpec(PipelineSpec spec) {
    this.spec = spec;
  }

  @Override
  public String toString() {
    return name + ": " + spec;
  }
}
