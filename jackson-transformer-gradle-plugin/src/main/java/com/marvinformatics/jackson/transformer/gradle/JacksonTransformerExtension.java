package com.marvinformatics.jackson.transformer.gradle;

import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

/// The `jacksonTransformer { }` block.
public abstract class JacksonTransformerExtension {

  /// Target Jackson major version, `3` (default) or `2`.
  public abstract Property<String> getTo();

  /// Classifier of the transformed jar; defaults to `jackson3` or `jackson2`.
  public abstract Property<String> getClassifier();

  /// Target Jackson version; defaults to the one this plugin was tested with.
  public abstract Property<String> getJacksonVersion();

  /// Class name globs (`**` spans packages) whose link errors only warn.
  public abstract ListProperty<String> getExcludes();

  /// Rewrite `new ObjectMapper()` to `JsonMapper.builderWithJackson2Defaults().build()`.
  public abstract Property<Boolean> getJackson2Defaults();

  /// Fail the build when the link check finds an error.
  public abstract Property<Boolean> getFailOnLinkError();
}
