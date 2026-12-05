package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.function.Supplier;

public class CustomNodeFixture implements Supplier<String> {

  @Override
  public String get() {
    try {
      var holder =
          new ObjectMapper()
              .readValue("{\"config\":{\"a\":{\"b\":\"c\"},\"d\":1}}", ConfigHolder.class);
      return holder.getConfig().flat().toString();
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
