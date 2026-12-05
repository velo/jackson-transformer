package com.marvinformatics.jackson.transformer;

/// Where the core reports progress; each build tool maps the levels onto its own logger.
@FunctionalInterface
public interface BuildLog {

  /// `DETAIL` is a clean link report, `NOTICE` one with warnings only; both default to `INFO`.
  enum Level {
    DETAIL,
    INFO,
    NOTICE,
    WARN,
    ERROR
  }

  void log(Level level, String message);
}
