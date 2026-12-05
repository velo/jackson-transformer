package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

public class UnsupportedFixture {

  public ObjectMapper configure(ObjectMapper parameter) {
    return parameter.enable(SerializationFeature.INDENT_OUTPUT);
  }
}
