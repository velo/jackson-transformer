package com.marvinformatics.jackson.transformer;

import java.util.regex.Pattern;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.Remapper;

/// Renames Jackson packages and types everywhere ASM sees a class name, including string literals
/// that spell out a fully qualified Jackson class name.
final class JacksonRemapper extends Remapper {

  private static final Pattern CLASS_NAME =
      Pattern.compile("(com\\.fasterxml\\.jackson|tools\\.jackson)(\\.[\\w$]+)+");

  private final MappingRules rules;

  JacksonRemapper(MappingRules rules) {
    super(Opcodes.ASM9);
    this.rules = rules;
  }

  @Override
  public String map(String internalName) {
    return rules.mapType(internalName);
  }

  @Override
  public String mapPackageName(String name) {
    var mapped = rules.mapType(name + "/");
    return mapped.substring(0, mapped.length() - 1);
  }

  @Override
  public String mapModuleName(String name) {
    return mapPackageName(name.replace('.', '/')).replace('/', '.');
  }

  @Override
  public Object mapValue(Object value) {
    if (value instanceof String text) {
      return mapClassName(text);
    }
    return super.mapValue(value);
  }

  String mapClassName(String text) {
    if (!CLASS_NAME.matcher(text).matches()) {
      return text;
    }
    return map(text.replace('.', '/')).replace('/', '.');
  }
}
