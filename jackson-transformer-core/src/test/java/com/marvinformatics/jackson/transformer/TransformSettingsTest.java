package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TransformSettingsTest {

  @Test
  void given_commaSeparatedValue_when_split_then_entriesTrimmedAndBlanksDropped() {
    assertThat(TransformSettings.splitCommaSeparatedNonBlank(" a, ,b ,")).containsExactly("a", "b");
  }

  @Test
  void given_nothingSet_when_createWithDefaults_then_failsOnLinkErrors() {
    assertThat(TransformSettings.createWithDefaults().failOnLinkError()).isTrue();
  }
}
