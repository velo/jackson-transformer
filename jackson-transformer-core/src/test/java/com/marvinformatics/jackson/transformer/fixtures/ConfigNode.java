package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.TreeMap;

public class ConfigNode extends ObjectNode {

  public ConfigNode() {
    super(JsonNodeFactory.instance);
  }

  public Map<String, String> flat() {
    var result = new TreeMap<String, String>();
    flatten(this, "", result);
    return result;
  }

  private static void flatten(JsonNode node, String prefix, Map<String, String> result) {
    if (node.isObject()) {
      var fields = node.fields();
      while (fields.hasNext()) {
        var field = fields.next();
        var key = prefix.isEmpty() ? field.getKey() : prefix + "." + field.getKey();
        flatten(field.getValue(), key, result);
      }
    } else {
      result.put(prefix, node.asText());
    }
  }
}
