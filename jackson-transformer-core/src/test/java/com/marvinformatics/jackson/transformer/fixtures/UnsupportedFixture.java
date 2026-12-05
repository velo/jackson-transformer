package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

public class UnsupportedFixture {

  public ObjectMapper enableIndentOutput(ObjectMapper mapper) {
    return mapper.enable(SerializationFeature.INDENT_OUTPUT);
  }

  public ObjectMapper enableThenDisable(ObjectMapper mapper) {
    return mapper
        .enable(SerializationFeature.INDENT_OUTPUT)
        .disable(SerializationFeature.WRAP_ROOT_VALUE);
  }

  public ObjectMapper assignAndEnable() {
    ObjectMapper assigned;
    (assigned = new ObjectMapper()).enable(SerializationFeature.INDENT_OUTPUT);
    return assigned;
  }
}
