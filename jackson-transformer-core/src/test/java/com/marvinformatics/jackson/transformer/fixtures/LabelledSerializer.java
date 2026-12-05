package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.marvinformatics.jackson.transformer.fixtures.MutatorFixture.Labelled;
import java.io.IOException;

public class LabelledSerializer extends JsonSerializer<Labelled> {

  @Override
  public void serialize(Labelled value, JsonGenerator generator, SerializerProvider provider)
      throws IOException {
    generator.writeString("custom:" + value.label);
  }
}
