package com.marvinformatics.jackson.transformer.fixture;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;

/// Nested configuration that Jackson 2 reads through `ConfigNodeDeserializer`.
public class ConfigNode extends ObjectNode {

  public ConfigNode() {
    super(JsonNodeFactory.instance);
  }

  /// Rejects dotted keys, which `asFlatMap` could not tell apart from nesting.
  @Override
  public <T extends JsonNode> T setAll(Map<String, ? extends JsonNode> properties) {
    properties.keySet().forEach(ConfigNode::requireUndotted);
    return super.setAll(properties);
  }

  private static void requireUndotted(String key) {
    if (key.contains(".")) {
      throw new IllegalArgumentException("Dotted key " + key);
    }
  }

  /// Flattens nested objects into `a.b.c` keys and joins array values with `;`.
  public Map<String, String> asFlatMap() {
    var result = new TreeMap<String, String>();
    flatten(this, "", result);
    return result;
  }

  private static void flatten(JsonNode node, String prefix, Map<String, String> result) {
    if (node.isObject()) {
      var fields = node.fields();
      while (fields.hasNext()) {
        var field = fields.next();
        flatten(
            field.getValue(),
            prefix.isEmpty() ? field.getKey() : prefix + "." + field.getKey(),
            result);
      }
    } else if (node.isArray()) {
      var values = new ArrayList<String>();
      node.elements().forEachRemaining(element -> values.add(element.asText()));
      result.put(prefix, String.join(";", values));
    } else {
      result.put(prefix, node.asText());
    }
  }
}
