package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;

public class ConfigNodeDeserializer extends JsonDeserializer<ConfigNode> {

  @Override
  public ConfigNode deserialize(JsonParser parser, DeserializationContext context)
      throws IOException {
    ObjectNode tree = parser.readValueAsTree();
    var node = new ConfigNode();
    tree.fields().forEachRemaining(e -> node.set(e.getKey(), e.getValue()));
    return node;
  }
}
