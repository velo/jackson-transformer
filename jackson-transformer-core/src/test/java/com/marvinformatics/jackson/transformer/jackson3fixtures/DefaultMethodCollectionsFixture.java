package com.marvinformatics.jackson.transformer.jackson3fixtures;

import java.util.function.Supplier;

public class DefaultMethodCollectionsFixture implements Supplier<String>, PropertyNames {

  @Override
  public String get() {
    return names();
  }
}
