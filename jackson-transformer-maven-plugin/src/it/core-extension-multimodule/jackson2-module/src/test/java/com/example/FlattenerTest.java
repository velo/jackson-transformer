package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.example.legacy.LegacyJson;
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
  void given_mapWithOneEntry_when_legacyJsonSerializes_then_returnsCompactJsonObject() throws Exception {
    assertEquals("{\"a\":1}", LegacyJson.serializeToJson(Map.of("a", 1)));
  }
}
