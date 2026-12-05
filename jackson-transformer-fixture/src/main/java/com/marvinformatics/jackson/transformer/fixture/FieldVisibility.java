package com.marvinformatics.jackson.transformer.fixture;

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.databind.ObjectMapper;

/// Jackson 3 has no `setVisibility` on the mapper and no rebuild rule covers it.
public class FieldVisibility {

  public static ObjectMapper createMapperWithAnyFieldVisibility() {
    var mapper = new ObjectMapper();
    mapper.setVisibility(PropertyAccessor.FIELD, Visibility.ANY);
    return mapper;
  }
}
