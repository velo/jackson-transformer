package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.function.Supplier;

public class DefaultsFixture implements Supplier<String> {

  public static class Bean {
    public String zeta = "z";
    public String alpha = "a";
  }

  @Override
  public String get() {
    try {
      return new ObjectMapper().writeValueAsString(new Bean());
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
