package com.marvinformatics.jackson.transformer;

public final class TransformationFailedException extends RuntimeException {

  public TransformationFailedException(String message) {
    super(message);
  }

  public TransformationFailedException(String message, Throwable cause) {
    super(message, cause);
  }
}
