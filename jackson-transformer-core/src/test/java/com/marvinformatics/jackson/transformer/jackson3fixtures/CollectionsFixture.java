package com.marvinformatics.jackson.transformer.jackson3fixtures;

import java.util.ArrayList;
import java.util.Map;
import java.util.function.Supplier;
import tools.jackson.databind.ObjectMapper;

public class CollectionsFixture implements Supplier<String> {

  @Override
  public String get() {
    var tree = new ObjectMapper().readTree("{\"a\":1,\"b\":[\"x\",\"y\"]}");
    var parts = new ArrayList<String>();
    tree.propertyNames().forEach(parts::add);
    parts.add(String.valueOf(tree.properties().size()));
    tree.properties().stream().map(Map.Entry::getKey).forEach(parts::add);
    for (var value : tree.get("b").values()) {
      parts.add(value.asString());
    }
    parts.add(String.valueOf(tree.get("b").values().isEmpty()));
    parts.add(String.valueOf(tree.propertyNames().contains("a")));
    return String.join(",", parts);
  }
}
