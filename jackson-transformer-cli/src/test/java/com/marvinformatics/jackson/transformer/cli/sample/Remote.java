package com.marvinformatics.jackson.transformer.cli.sample;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

public class Remote {

  public ObjectMapper indent(ObjectMapper mapper) {
    return mapper.enable(SerializationFeature.INDENT_OUTPUT);
  }
}
