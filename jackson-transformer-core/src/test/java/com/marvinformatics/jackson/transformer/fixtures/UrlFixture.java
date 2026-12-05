package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.function.Supplier;

public class UrlFixture implements Supplier<String> {

  @Override
  public String get() {
    var url = UrlFixture.class.getResource("url-fixture.json");
    var mapper = new ObjectMapper();
    try {
      var fixtureProperties = mapper.readValue(url, new TypeReference<Map<String, Object>>() {});
      return mapper.readTree(url).get("name").asText()
          + ","
          + mapper.readValue(url, Map.class).size()
          + ","
          + fixtureProperties.get("count")
          + ","
          + mapper.readerFor(Map.class).readValue(url);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
