package com.marvinformatics.jackson.transformer;

import java.util.List;
import java.util.stream.Collectors;

/// Everything the link check found, errors first.
public record LinkReport(List<LinkProblem> problems) {

  public LinkReport {
    problems = List.copyOf(problems);
  }

  public List<LinkProblem> errors() {
    return problems.stream().filter(p -> p.severity() == LinkProblem.Severity.ERROR).toList();
  }

  public List<LinkProblem> warnings() {
    return problems.stream().filter(p -> p.severity() == LinkProblem.Severity.WARNING).toList();
  }

  public boolean hasErrors() {
    return !errors().isEmpty();
  }

  public String format() {
    if (problems.isEmpty()) {
      return "Link check passed: every Jackson reference resolves.";
    }
    var header =
        "Link check: " + errors().size() + " error(s), " + warnings().size() + " warning(s)";
    return problems.stream()
        .sorted((a, b) -> a.severity().compareTo(b.severity()))
        .map(p -> "  " + p)
        .collect(Collectors.joining(System.lineSeparator(), header + System.lineSeparator(), ""));
  }
}
