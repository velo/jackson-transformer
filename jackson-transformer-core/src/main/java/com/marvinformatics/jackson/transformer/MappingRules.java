package com.marvinformatics.jackson.transformer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/// The data-driven mapping table, resolved for one [Direction].
public final class MappingRules {

  static final String RESOURCE = "jackson-2-3.mappings";

  /// A package prefix rename; both sides end with `/`.
  public record PackageRule(String from, String to) {}

  /// A method rename; a `null` descriptor matches any, a `null` new descriptor keeps the old one.
  ///
  /// The `then` call is inserted after the renamed call, or, when `removesThen`, must follow it and
  /// is dropped.
  public record MethodRule(
      String owner,
      String name,
      String descriptor,
      String newName,
      String newDescriptor,
      String thenOwner,
      String thenName,
      String thenDescriptor,
      boolean removesThen) {

    boolean matches(String name, String descriptor) {
      return this.name.equals(name)
          && (this.descriptor == null || this.descriptor.equals(descriptor));
    }

    boolean hasAdapter() {
      return thenOwner != null;
    }
  }

  /// A static or instance field moved to another owner.
  public record FieldRule(String owner, String name, String newOwner, String newName) {}

  /// A mutator of a mapper that Jackson 3 only offers on its builder.
  public record RebuildRule(String owner, String mutatorName, String builderMethodName) {}

  private final List<PackageRule> packages;
  private final Map<String, String> types;
  private final List<MethodRule> methods;
  private final List<FieldRule> fields;
  private final List<RebuildRule> rebuildRules;

  private MappingRules(
      List<PackageRule> packages,
      Map<String, String> types,
      List<MethodRule> methods,
      List<FieldRule> fields,
      List<RebuildRule> rebuilds) {
    this.packages =
        packages.stream()
            .sorted(Comparator.comparingInt((PackageRule p) -> p.from().length()).reversed())
            .toList();
    this.types = Map.copyOf(types);
    this.methods = List.copyOf(methods);
    this.fields = List.copyOf(fields);
    this.rebuildRules = List.copyOf(rebuilds);
  }

  public static MappingRules forDirection(Direction direction) {
    var lines = readLines();
    var forward = parse(lines, false);
    return direction == Direction.TO_JACKSON_3 ? forward.resolved() : forward.inverted(lines);
  }

  public List<PackageRule> packages() {
    return packages;
  }

  public Map<String, String> types() {
    return types;
  }

  public List<MethodRule> methods() {
    return methods;
  }

  public List<FieldRule> fields() {
    return fields;
  }

  public List<RebuildRule> rebuildRules() {
    return rebuildRules;
  }

  /// Maps an internal class name, or returns it unchanged.
  public String mapType(String internalName) {
    var exact = types.get(internalName);
    if (exact != null) {
      return exact;
    }
    var nested = internalName.indexOf('$');
    if (nested > 0) {
      var outer = types.get(internalName.substring(0, nested));
      if (outer != null) {
        return outer + internalName.substring(nested);
      }
    }
    for (var rule : packages) {
      if (internalName.startsWith(rule.from())) {
        return rule.to() + internalName.substring(rule.from().length());
      }
    }
    return internalName;
  }

  /// Maps every class name inside a method or field descriptor.
  public String mapDescriptor(String descriptor) {
    var out = new StringBuilder(descriptor.length());
    var i = 0;
    while (i < descriptor.length()) {
      var c = descriptor.charAt(i);
      out.append(c);
      i++;
      if (c == 'L') {
        var end = descriptor.indexOf(';', i);
        out.append(mapType(descriptor.substring(i, end))).append(';');
        i = end + 1;
      }
    }
    return out.toString();
  }

  private MappingRules resolved() {
    var mappedMethods =
        methods.stream()
            .map(
                m ->
                    new MethodRule(
                        mapType(m.owner()),
                        m.name(),
                        m.descriptor() == null ? null : mapDescriptor(m.descriptor()),
                        m.newName(),
                        m.newDescriptor() == null ? null : mapDescriptor(m.newDescriptor()),
                        m.thenOwner(),
                        m.thenName(),
                        m.thenDescriptor(),
                        false))
            .toList();
    var mappedFields =
        fields.stream()
            .map(
                f ->
                    new FieldRule(mapType(f.owner()), f.name(), mapType(f.newOwner()), f.newName()))
            .toList();
    var mappedRebuilds =
        rebuildRules.stream()
            .map(r -> new RebuildRule(mapType(r.owner()), r.mutatorName(), r.builderMethodName()))
            .toList();
    return new MappingRules(packages, types, mappedMethods, mappedFields, mappedRebuilds);
  }

  private MappingRules inverted(List<String> lines) {
    var bidirectional = parse(lines, true);
    var invertedPackages =
        bidirectional.packages.stream().map(p -> new PackageRule(p.to(), p.from())).toList();
    var invertedTypes = new LinkedHashMap<String, String>();
    bidirectional.types.forEach(
        (from, to) -> {
          var previous = invertedTypes.put(to, from);
          if (previous != null) {
            throw new IllegalStateException("Ambiguous reverse type mapping for " + to);
          }
        });
    var invertedMethods =
        bidirectional.methods.stream()
            .map(
                m ->
                    new MethodRule(
                        m.owner(),
                        m.newName(),
                        m.descriptor() == null
                            ? null
                            : Objects.requireNonNullElse(m.newDescriptor(), m.descriptor()),
                        m.name(),
                        m.newDescriptor() == null ? null : m.descriptor(),
                        m.thenOwner(),
                        m.thenName(),
                        m.thenDescriptor(),
                        m.hasAdapter()))
            .toList();
    var invertedFields =
        bidirectional.fields.stream()
            .map(f -> new FieldRule(f.newOwner(), f.newName(), f.owner(), f.name()))
            .toList();
    return new MappingRules(
        invertedPackages, invertedTypes, invertedMethods, invertedFields, List.of());
  }

  private static List<String> readLines() {
    var stream = MappingRules.class.getResourceAsStream(RESOURCE);
    if (stream == null) {
      throw new IllegalStateException("Missing mapping resource " + RESOURCE);
    }
    try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
      return reader
          .lines()
          .map(String::strip)
          .filter(l -> !l.isEmpty() && !l.startsWith("#"))
          .toList();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static MappingRules parse(List<String> lines, boolean bidirectionalOnly) {
    var packages = new ArrayList<PackageRule>();
    var types = new LinkedHashMap<String, String>();
    var methods = new ArrayList<MethodRule>();
    var fields = new ArrayList<FieldRule>();
    var rebuilds = new ArrayList<RebuildRule>();
    for (var line : lines) {
      var tokens = line.split("\\s+");
      var kind = tokens[0];
      var oneWay = kind.endsWith(">");
      if (oneWay && bidirectionalOnly) {
        continue;
      }
      switch (oneWay ? kind.substring(0, kind.length() - 1) : kind) {
        case "package" -> packages.add(new PackageRule(tokens[1], tokens[2]));
        case "type" -> types.put(tokens[1], tokens[2]);
        case "method" -> methods.add(method(tokens, line));
        case "field" -> fields.add(new FieldRule(tokens[1], tokens[2], tokens[3], tokens[4]));
        case "rebuild" -> rebuilds.add(new RebuildRule(tokens[1], tokens[2], tokens[3]));
        default -> throw new IllegalStateException("Unknown mapping: " + line);
      }
    }
    return new MappingRules(packages, types, methods, fields, rebuilds);
  }

  private static MethodRule method(String[] tokens, String line) {
    if (tokens.length < 5) {
      throw new IllegalStateException("Malformed method mapping: " + line);
    }
    var newDescriptor = tokens.length > 5 ? anyAsNull(tokens[5]) : null;
    String thenOwner = null;
    String thenName = null;
    String thenDescriptor = null;
    if (tokens.length > 7) {
      var dot = tokens[6].lastIndexOf('.');
      thenOwner = tokens[6].substring(0, dot);
      thenName = tokens[6].substring(dot + 1);
      thenDescriptor = tokens[7];
    }
    return new MethodRule(
        tokens[1],
        tokens[2],
        anyAsNull(tokens[3]),
        tokens[4],
        newDescriptor,
        thenOwner,
        thenName,
        thenDescriptor,
        false);
  }

  private static String anyAsNull(String token) {
    return "*".equals(token) ? null : token;
  }
}
