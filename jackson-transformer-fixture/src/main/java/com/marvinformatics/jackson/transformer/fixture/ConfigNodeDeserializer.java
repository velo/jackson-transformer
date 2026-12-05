package com.marvinformatics.jackson.transformer.fixture;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;

public class ConfigNodeDeserializer extends JsonDeserializer<ConfigNode> {

  @Override
  public ConfigNode deserialize(JsonParser parser, DeserializationContext context)
      throws IOException {
    JsonNode tree = parser.readValueAsTree();
    var node = new ConfigNode();
    var names = tree.fieldNames();
    while (names.hasNext()) {
      var name = names.next();
      node.set(name, tree.get(name));
    }
    return node;
  }
}
