package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class OnlyOnJackson2Test {

  @Test
  void given_jackson2Mapper_when_inspected_then_isJackson2() {
    assertEquals("com.fasterxml.jackson.databind", new ObjectMapper().getClass().getPackageName());
  }
}
