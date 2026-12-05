package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

public class ConfigHolder {

  @JsonDeserialize(using = ConfigNodeDeserializer.class)
  private ConfigNode config;

  public ConfigNode getConfig() {
    return config;
  }

  public void setConfig(ConfigNode config) {
    this.config = config;
  }

  @JsonIgnore
  public String getIgnored() {
    return "ignored";
  }
}
