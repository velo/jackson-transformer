package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.function.Supplier;

public class ExceptionFixture implements Supplier<String> {

  @Override
  public String get() {
    try {
      new ObjectMapper().readTree("{broken");
      return "parsed";
    } catch (JsonProcessingException e) {
      return "caught " + e.getClass().getSimpleName();
    }
  }
}
