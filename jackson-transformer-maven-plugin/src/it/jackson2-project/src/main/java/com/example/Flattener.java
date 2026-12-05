package com.example;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.TreeMap;

public class Flattener {

  private final ObjectMapper mapper = new ObjectMapper();

  public Map<String, String> flatten(String json) throws JsonProcessingException {
    var result = new TreeMap<String, String>();
    flatten(mapper.readTree(json), "", result);
    return result;
  }

  private static void flatten(JsonNode node, String prefix, Map<String, String> result) {
    if (node.isObject()) {
      var fields = node.fields();
      while (fields.hasNext()) {
        var field = fields.next();
        flatten(field.getValue(), prefix.isEmpty() ? field.getKey() : prefix + "." + field.getKey(), result);
      }
    } else {
      result.put(prefix, node.asText());
    }
  }
}
