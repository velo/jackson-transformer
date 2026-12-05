package com.marvinformatics.jackson.transformer;

import java.util.Optional;
import java.util.function.Function;

/// A decision of the core: go on with a value, skip for a reason, or fail with a message.
public sealed interface Outcome<T> {

  record Done<T>(T value) implements Outcome<T> {}

  record Skipped<T>(String reason) implements Outcome<T> {}

  record Failed<T>(String message) implements Outcome<T> {}

  default <X extends Exception> Optional<T> orThrow(Function<String, X> failure) throws X {
    if (this instanceof Failed<T> failed) {
      throw failure.apply(failed.message());
    }
    return this instanceof Done<T> done ? Optional.of(done.value()) : Optional.empty();
  }
}
