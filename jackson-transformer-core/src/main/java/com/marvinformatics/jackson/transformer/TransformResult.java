package com.marvinformatics.jackson.transformer;

import java.util.List;

/// What a transformation changed and what its link check found.
public record TransformResult(
    int classes, int resources, int rewrites, LinkReport report, List<String> notes) {

  public TransformResult {
    notes = List.copyOf(notes);
  }

  public String summary() {
    return "Transformed "
        + classes
        + " class(es), "
        + resources
        + " resource(s), "
        + rewrites
        + " member rewrite(s)";
  }
}
