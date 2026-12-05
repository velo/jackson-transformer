package com.marvinformatics.jackson.transformer.jackson3fixtures;

import tools.jackson.databind.ObjectMapper;

public interface PropertyNames {

  default String names() {
    var tree = new ObjectMapper().readTree("{\"a\":1,\"b\":2}");
    return String.join(",", tree.propertyNames()) + "," + tree.propertyNames().size();
  }
}
