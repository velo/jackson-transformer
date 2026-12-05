package com.example;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

public class Unsupported {

  public ObjectMapper enableIndentOutput(ObjectMapper mapper) {
    return mapper.enable(SerializationFeature.INDENT_OUTPUT);
  }
}
