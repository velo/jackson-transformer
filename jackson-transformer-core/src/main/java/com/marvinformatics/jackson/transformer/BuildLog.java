package com.marvinformatics.jackson.transformer;

/// Where the core reports progress; each build tool maps the levels onto its own logger.
@FunctionalInterface
public interface BuildLog {

  enum Level {
    CLEAN_LINK_REPORT,
    INFO,
    LINK_REPORT_WARNINGS,
    WARN,
    ERROR
  }

  void log(Level level, String message);
}
