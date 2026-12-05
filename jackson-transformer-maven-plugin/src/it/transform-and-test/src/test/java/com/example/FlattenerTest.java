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
  void given_testUsingJackson2Api_when_runTransformed_then_runsOnJackson3() throws Exception {
    var mapper = new ObjectMapper();
    var expected = System.getProperty("expected.mapper.package", "com.fasterxml.jackson.databind");
    assertEquals(expected, mapper.getClass().getPackageName());
  }
}
