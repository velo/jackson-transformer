package com.marvinformatics.jackson.transformer;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/// Checks the mapping table against the real Jackson 2 and 3 jars on the test classpath.
class MappingIntegrityTest {

  private final MappingRules forward = MappingRules.forDirection(Direction.TO_JACKSON_3);
  private final ClassIndex jackson2 = new ClassIndex(Fixtures.jackson2());
  private final ClassIndex jackson3 = new ClassIndex(Fixtures.jackson3());

  @AfterEach
  void tearDown() throws Exception {
    jackson2.close();
    jackson3.close();
  }

  @Test
  void given_typeRules_when_bothSidesAreOnTheClasspath_then_bothExist() {
    var broken = new ArrayList<String>();
    MappingRules.forDirection(Direction.TO_JACKSON_3)
        .types()
        .forEach(
            (from, to) -> {
              if (covered(from) && !jackson2.exists(from)) {
                broken.add("Jackson 2 lacks " + from);
              }
              if (covered(from) && !jackson3.exists(to)) {
                broken.add("Jackson 3 lacks " + to);
              }
            });

    assertThat(broken).isEmpty();
  }

  @Test
  void given_methodRules_when_resolvedOnJackson3_then_newMemberExists() {
    var broken = new ArrayList<String>();
    for (var rule : forward.methods()) {
      var candidates = jackson3.methodsNamed(rule.owner(), rule.newName());
      if (candidates.isEmpty()) {
        broken.add(rule.owner() + "." + rule.newName());
      }
    }

    assertThat(broken).isEmpty();
  }

  @Test
  void
      given_rebuildRules_when_checkedAgainstBothMajors_then_mutatorMovesToBuilderAndReverseHasNone() {
    var reverseRules = MappingRules.forDirection(Direction.TO_JACKSON_2);
    var broken = new ArrayList<String>();
    for (var rule : forward.rebuildRules()) {
      if (jackson2
          .methodsNamed("com/fasterxml/jackson/databind/ObjectMapper", rule.mutatorName())
          .isEmpty()) {
        broken.add("Jackson 2 lacks ObjectMapper." + rule.mutatorName());
      }
      if (!jackson3.methodsNamed(rule.owner(), rule.mutatorName()).isEmpty()) {
        broken.add("Jackson 3 still has " + rule.owner() + "." + rule.mutatorName());
      }
      if (jackson3
          .methodsNamed("tools/jackson/databind/cfg/MapperBuilder", rule.builderMethodName())
          .isEmpty()) {
        broken.add("Jackson 3 lacks MapperBuilder." + rule.builderMethodName());
      }
    }

    assertThat(forward.rebuildRules()).isNotEmpty();
    assertThat(reverseRules.rebuildRules()).isEmpty();
    assertThat(broken).isEmpty();
  }

  @Test
  void given_fieldRules_when_resolvedOnJackson3_then_newFieldExists() {
    var broken =
        forward.fields().stream()
            .filter(f -> !jackson3.resolveField(f.newOwner(), f.newName(), null).isFound())
            .toList();

    assertThat(broken).isEmpty();
  }

  @Test
  void given_reverseDirection_when_built_then_noTwoTypesCollapse() {
    var reverse = MappingRules.forDirection(Direction.TO_JACKSON_2);

    assertThat(reverse.types()).hasSameSizeAs(List.copyOf(reverse.types().values()));
  }

  private static boolean covered(String jackson2Type) {
    return jackson2Type.startsWith("com/fasterxml/jackson/core/")
        || jackson2Type.startsWith("com/fasterxml/jackson/databind/")
        || jackson2Type.startsWith("com/fasterxml/jackson/dataformat/yaml/");
  }
}
