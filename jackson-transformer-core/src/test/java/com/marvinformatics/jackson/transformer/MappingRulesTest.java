package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MappingRulesTest {

  private final MappingRules underTest = MappingRules.forDirection(Direction.TO_JACKSON_3);

  @Test
  void given_databindPackage_when_mapType_then_movesToToolsJackson() {
    assertThat(underTest.mapType("com/fasterxml/jackson/databind/ObjectMapper"))
        .isEqualTo("tools/jackson/databind/ObjectMapper");
  }

  @Test
  void given_renamedType_when_mapType_then_typeRuleWinsOverPackage() {
    assertThat(underTest.mapType("com/fasterxml/jackson/databind/JsonDeserializer"))
        .isEqualTo("tools/jackson/databind/ValueDeserializer");
    assertThat(underTest.mapType("com/fasterxml/jackson/databind/JsonDeserializer$None"))
        .isEqualTo("tools/jackson/databind/ValueDeserializer$None");
  }

  @Test
  void given_annotationPackage_when_mapType_then_itIsShared() {
    assertThat(underTest.mapType("com/fasterxml/jackson/annotation/JsonIgnore"))
        .isEqualTo("com/fasterxml/jackson/annotation/JsonIgnore");
  }

  @Test
  void given_mostSpecificPackage_when_mapType_then_longestPrefixWins() {
    assertThat(underTest.mapType("com/fasterxml/jackson/datatype/jsr310/JavaTimeModule"))
        .isEqualTo("tools/jackson/databind/ext/javatime/JavaTimeModule");
  }

  @Test
  void given_descriptor_when_mapDescriptor_then_everyClassIsMapped() {
    assertThat(
            underTest.mapDescriptor(
                "(Lcom/fasterxml/jackson/core/JsonParser;I[Lcom/fasterxml/jackson/databind/JsonNode;)V"))
        .isEqualTo("(Ltools/jackson/core/JsonParser;I[Ltools/jackson/databind/JsonNode;)V");
  }

  @Test
  void given_reverseDirection_when_mapType_then_rulesAreInverted() {
    var reverse = MappingRules.forDirection(Direction.TO_JACKSON_2);

    assertThat(reverse.mapType("tools/jackson/databind/ValueSerializer"))
        .isEqualTo("com/fasterxml/jackson/databind/JsonSerializer");
    assertThat(reverse.mapType("tools/jackson/core/exc/StreamReadException"))
        .isEqualTo("com/fasterxml/jackson/core/exc/StreamReadException");
    assertThat(reverse.methods())
        .anySatisfy(
            m -> {
              assertThat(m.owner()).isEqualTo("com/fasterxml/jackson/databind/JsonNode");
              assertThat(m.name()).isEqualTo("asString");
              assertThat(m.newName()).isEqualTo("asText");
            });
  }
}
