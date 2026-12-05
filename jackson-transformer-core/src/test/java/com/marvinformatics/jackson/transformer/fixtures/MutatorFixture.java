package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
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
    var wrapRootMapper = new ObjectMapper();
    wrapRootMapper
        .enable(SerializationFeature.WRAP_ROOT_VALUE)
        .configure(SerializationFeature.INDENT_OUTPUT, false);
    var emptyBeansMapper = new ObjectMapper().disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);
    finalMapper.enable(SerializationFeature.WRAP_ROOT_VALUE);
    try {
      return String.join(
          "|",
          mapper.writeValueAsString(new Item()),
          mapper.writeValueAsString(new Labelled()),
          shared.writeValueAsString(new Item()),
          wrapRootMapper.writeValueAsString(new Item()),
          emptyBeansMapper.writeValueAsString(new Object()),
          finalMapper.writeValueAsString(new Labelled()),
          String.valueOf(mapper == shared));
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
