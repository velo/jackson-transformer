package com.example.legacy;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

public class LegacyJson {

  public static String serializeToJson(Object objectToSerialize) throws JsonProcessingException {
    return new ObjectMapper().writeValueAsString(objectToSerialize);
  }
}
