package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.util.List;
import java.util.function.Supplier;

public class MutatorFixture implements Supplier<String> {

  private static ObjectMapper shared = new ObjectMapper();

  private ObjectMapper mapper = new ObjectMapper();

  private final ObjectMapper finalMapper = new ObjectMapper();

  public static class Item {
    public String camelName = "v";
    public String missing;
  }

  public static class Labelled {
    public String label = "l";
  }

  @Override
  public String get() {
    mapper.registerModule(
        new SimpleModule().addSerializer(Labelled.class, new LabelledSerializer()));
    mapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
    shared.setPropertyNamingStrategy(PropertyNamingStrategies.SNAKE_CASE);
    var local = new ObjectMapper();
    local
        .enable(SerializationFeature.WRAP_ROOT_VALUE)
        .configure(SerializationFeature.INDENT_OUTPUT, false);
    var built = new ObjectMapper().disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
    finalMapper.enable(SerializationFeature.WRAP_ROOT_VALUE);
    try {
      return String.join(
          "|",
          mapper.writeValueAsString(new Item()),
          mapper.writeValueAsString(new Labelled()),
          shared.writeValueAsString(new Item()),
          local.writeValueAsString(new Item()),
          built.writeValueAsString(new Object()),
          finalMapper.writeValueAsString(new Labelled()),
          String.valueOf(List.of(mapper == shared)));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
