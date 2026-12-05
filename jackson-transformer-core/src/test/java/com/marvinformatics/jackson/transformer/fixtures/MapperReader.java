package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;

public interface MapperReader {

  ObjectMapper WRAPPING = new ObjectMapper().enable(SerializationFeature.WRAP_ROOT_VALUE);

  default String read() throws IOException {
    var url = MapperReader.class.getResource("url-fixture.json");
    var nonNullMapper = new ObjectMapper();
    nonNullMapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
    return nonNullMapper.readTree(url).get("name").asText()
        + "|"
        + nonNullMapper.writeValueAsString(new MutatorFixture.Item())
        + "|"
        + WRAPPING.writeValueAsString(new MutatorFixture.Labelled());
  }
}
