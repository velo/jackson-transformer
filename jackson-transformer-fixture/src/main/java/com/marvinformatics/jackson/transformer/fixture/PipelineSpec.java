package com.marvinformatics.jackson.transformer.fixture;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.util.List;
import java.util.Map;

public class PipelineSpec {

  private int parallelism;

  private List<String> tags;

  private MemorySize memory;

  @JsonProperty("configuration")
  @JsonDeserialize(using = ConfigNodeDeserializer.class)
  private ConfigNode configuration = new ConfigNode();

  public int getParallelism() {
    return parallelism;
  }

  public void setParallelism(int parallelism) {
    this.parallelism = parallelism;
  }

  public List<String> getTags() {
    return tags;
  }

  public void setTags(List<String> tags) {
    this.tags = tags;
  }

  public MemorySize getMemory() {
    return memory;
  }

  public void setMemory(MemorySize memory) {
    this.memory = memory;
  }

  public ConfigNode getConfiguration() {
    return configuration;
  }

  @JsonIgnore
  public void setConfiguration(Map<String, String> flat) {
    configuration = new ConfigNode();
    flat.forEach(configuration::put);
  }

  @Override
  public String toString() {
    return "parallelism="
        + parallelism
        + ", tags="
        + tags
        + ", memory="
        + memory
        + ", configuration="
        + configuration.asFlatMap();
  }
}
