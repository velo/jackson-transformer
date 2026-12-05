package com.marvinformatics.jackson.transformer.fixtures;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.function.Supplier;

public class TreeFixture implements Supplier<String> {

  @Override
  public String get() {
    try {
      var mapper = new ObjectMapper();
      var tree = mapper.readTree("{\"a\":\"1\",\"b\":[\"x\",\"y\"]}");
      var parts = new ArrayList<String>();
      var fields = tree.fields();
      while (fields.hasNext()) {
        var field = fields.next();
        parts.add(field.getKey() + "=" + field.getValue().isTextual());
      }
      tree.fieldNames().forEachRemaining(parts::add);
      tree.get("b").elements().forEachRemaining(e -> parts.add(e.asText()));
      ObjectNode object = mapper.createObjectNode();
      JsonNode added = object.put("c", tree.get("a"));
      object.set("d", mapper.getNodeFactory().textNode("z"));
      parts.add(String.valueOf(added));
      parts.add(mapper.writeValueAsString(object));
      return String.join(",", parts);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
