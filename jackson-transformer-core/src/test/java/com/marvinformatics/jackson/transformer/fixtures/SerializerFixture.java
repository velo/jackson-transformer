package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.function.Supplier;

public class SerializerFixture implements Supplier<String> {

  @Override
  public String get() {
    try {
      return new ObjectMapper().writeValueAsString(new Point("p", 3, List.of("t")));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
