package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class FlattenerTest {

  @Test
  void given_nestedJson_when_flatten_then_dottedKeys() {
    assertEquals(
        Map.of("a.b", "1", "c", "x"), new Flattener().flatten("{\"a\":{\"b\":1},\"c\":\"x\"}"));
  }

  @Test
  void given_jackson3Api_when_run_then_reportsTheJacksonItRunsOn() {
    System.out.println("mapper=" + new ObjectMapper().getClass().getPackageName());
  }
}
