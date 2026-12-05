package com.example;

import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public class Flattener {

  private final ObjectMapper mapper = new ObjectMapper();

  public Map<String, String> flatten(String json) {
    var result = new TreeMap<String, String>();
    flatten(mapper.readTree(json), "", result);
    return result;
  }

  private static void flatten(JsonNode node, String prefix, Map<String, String> result) {
    if (node.isObject()) {
      for (var name : node.propertyNames()) {
        flatten(node.get(name), prefix.isEmpty() ? name : prefix + "." + name, result);
      }
    } else {
      result.put(prefix, node.asString());
    }
  }
}
