package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class OnlyOnJackson3Test {

  @Test
  void given_defaultObjectMapper_when_packageNameRead_then_isToolsJacksonDatabind() {
    assertEquals("tools.jackson.databind", new ObjectMapper().getClass().getPackageName());
  }
}
