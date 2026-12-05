package com.marvinformatics.jackson.transformer;

import java.util.List;

public record TestSettings(
    boolean skipTests, List<String> testIncludes, List<String> testExcludes, String argLine) {

  public TestSettings {
    testIncludes = List.copyOf(testIncludes);
    testExcludes = List.copyOf(testExcludes);
    argLine = argLine == null ? "" : argLine.trim();
  }
}
