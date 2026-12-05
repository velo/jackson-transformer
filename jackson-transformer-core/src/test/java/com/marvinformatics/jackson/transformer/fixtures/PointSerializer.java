package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import java.io.IOException;

public class PointSerializer extends JsonSerializer<Point> {

  @Override
  public void serialize(Point value, JsonGenerator generator, SerializerProvider provider)
      throws IOException {
    generator.writeStartObject();
    generator.writeStringField("label", value.label());
    generator.writeNumberField("x", value.x());
    generator.writeFieldName("tags");
    generator.writeObject(value.tags());
    generator.writeEndObject();
  }
}
