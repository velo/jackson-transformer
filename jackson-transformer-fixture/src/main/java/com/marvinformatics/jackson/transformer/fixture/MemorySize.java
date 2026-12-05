package com.marvinformatics.jackson.transformer.fixture;

import com.fasterxml.jackson.annotation.JsonValue;

public record MemorySize(long megabytes) {

  static MemorySize parse(String text) {
    var normalizedText = text.trim().toLowerCase();
    var amount = Long.parseLong(normalizedText.substring(0, normalizedText.length() - 1));
    return new MemorySize(normalizedText.endsWith("g") ? amount * 1024 : amount);
  }

  @JsonValue
  @Override
  public String toString() {
    return megabytes + "m";
  }
}
