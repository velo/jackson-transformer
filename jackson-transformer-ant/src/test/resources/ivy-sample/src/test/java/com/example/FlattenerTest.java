package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FlattenerTest {

  @Test
  void given_nestedJson_when_flatten_then_dottedKeys() throws Exception {
    assertEquals(
        Map.of("a.b", "1", "c", "x"), new Flattener().flatten("{\"a\":{\"b\":1},\"c\":\"x\"}"));
  }

  @Test
  void given_jackson2Api_when_run_then_reportsTheJacksonItRunsOn() {
    System.out.println("mapper=" + new ObjectMapper().getClass().getPackageName());
  }

  @Test
  void given_testClasspath_when_loadingJackson2ObjectMapperByName_then_classIsPresent() throws Exception {
    Class.forName(String.join(".", "com", "fasterxml", "jackson", "databind", "ObjectMapper"));
  }
}
