package com.marvinformatics.jackson.transformer.maven;

import java.io.Writer;
import org.apache.maven.plugin.logging.Log;

/// Forwards a child process's output to the Maven log, one line at a time.
final class LogWriter extends Writer {

  private final Log log;
  private final StringBuilder line = new StringBuilder();

  LogWriter(Log log) {
    this.log = log;
  }

  @Override
  public void write(char[] buffer, int offset, int length) {
    for (var i = offset; i < offset + length; i++) {
      if (buffer[i] == '\n') {
        flush();
      } else if (buffer[i] != '\r') {
        line.append(buffer[i]);
      }
    }
  }

  @Override
  public void flush() {
    if (!line.isEmpty()) {
      log.info(line.toString());
      line.setLength(0);
    }
  }

  @Override
  public void close() {
    flush();
  }
}
