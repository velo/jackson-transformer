package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class OnlyOnJackson3Test {

  @Test
  void given_jackson3Mapper_when_inspected_then_isJackson3() {
    assertEquals("tools.jackson.databind", new ObjectMapper().getClass().getPackageName());
  }
}
