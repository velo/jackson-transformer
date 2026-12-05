package com.marvinformatics.jackson.transformer.fixture;

import com.fasterxml.jackson.annotation.JsonValue;

public record MemorySize(long megabytes) {

  static MemorySize parse(String text) {
    var value = text.trim().toLowerCase();
    var amount = Long.parseLong(value.substring(0, value.length() - 1));
    return new MemorySize(value.endsWith("g") ? amount * 1024 : amount);
  }

  @JsonValue
  @Override
  public String toString() {
    return megabytes + "m";
  }
}
