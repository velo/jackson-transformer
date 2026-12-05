package com.marvinformatics.jackson.transformer.fixtures;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.function.Supplier;

public class DefaultMethodFixture implements Supplier<String>, MapperReader {

  @Override
  public String get() {
    try {
      return read();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
