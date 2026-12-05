package com.marvinformatics.jackson.transformer.fixture;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import java.io.IOException;

public class MemorySizeDeserializer extends JsonDeserializer<MemorySize> {

  @Override
  public MemorySize deserialize(JsonParser parser, DeserializationContext context)
      throws IOException {
    return MemorySize.parse(parser.getText());
  }
}
