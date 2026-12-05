package com.marvinformatics.jackson.transformer;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

/// Class hierarchy and member lookup over the transformed classes, a classpath and the JDK.
final class ClassIndex implements AutoCloseable {

  record Member(String owner, String name, String descriptor, int access) {
    boolean isFinal() {
      return (access & Opcodes.ACC_FINAL) != 0;
    }

    boolean isAbstract() {
      return (access & Opcodes.ACC_ABSTRACT) != 0;
    }

    boolean isStatic() {
      return (access & Opcodes.ACC_STATIC) != 0;
    }

    boolean isPrivate() {
      return (access & Opcodes.ACC_PRIVATE) != 0;
    }
  }

  record ClassInfo(
      String name,
      String superName,
      List<String> interfaces,
      int access,
      List<Member> methods,
      List<Member> fields) {

    boolean isInterface() {
      return (access & Opcodes.ACC_INTERFACE) != 0;
    }

    boolean isAbstract() {
      return (access & Opcodes.ACC_ABSTRACT) != 0;
    }

    Optional<Member> method(String name, String descriptor) {
      return methods.stream()
          .filter(m -> m.name().equals(name) && m.descriptor().equals(descriptor))
          .findFirst();
    }

    Optional<Member> field(String name, String descriptor) {
      return fields.stream()
          .filter(
              f ->
                  f.name().equals(name)
                      && (descriptor == null || f.descriptor().equals(descriptor)))
          .findFirst();
    }

    static ClassInfo of(ClassNode node) {
      var methods =
          node.methods.stream().map(m -> new Member(node.name, m.name, m.desc, m.access)).toList();
      var fields =
          node.fields.stream().map(f -> new Member(node.name, f.name, f.desc, f.access)).toList();
      return new ClassInfo(
          node.name, node.superName, List.copyOf(node.interfaces), node.access, methods, fields);
    }
  }

  /// Outcome of a lookup that may run into classes the index cannot see.
  record Lookup<T>(T value, String unknownClass) {
    static <T> Lookup<T> found(T value) {
      return new Lookup<>(value, null);
    }

    static <T> Lookup<T> missing() {
      return new Lookup<>(null, null);
    }

    static <T> Lookup<T> unknown(String className) {
      return new Lookup<>(null, className);
    }

    boolean isFound() {
      return value != null;
    }

    boolean isUnknown() {
      return value == null && unknownClass != null;
    }
  }

  private final Map<String, ClassInfo> overlay = new HashMap<>();
  private final List<ZipFile> jars = new ArrayList<>();
  private final List<Path> directories = new ArrayList<>();
  private final Map<String, Optional<ClassInfo>> cache = new HashMap<>();
  private final Map<String, List<String>> jdkModulesByPackage = new HashMap<>();
  private final FileSystem jrt = FileSystems.getFileSystem(URI.create("jrt:/"));

  ClassIndex(List<Path> classpath) {
    for (var entry : classpath) {
      if (Files.isDirectory(entry)) {
        directories.add(entry);
      } else if (Files.isRegularFile(entry)) {
        try {
          jars.add(new ZipFile(entry.toFile()));
        } catch (IOException e) {
          throw new UncheckedIOException("Cannot open classpath entry " + entry, e);
        }
      }
    }
  }

  void putOverlay(ClassInfo info) {
    overlay.put(info.name(), info);
  }

  boolean isOverlay(String name) {
    return overlay.containsKey(name);
  }

  Optional<ClassInfo> find(String name) {
    var local = overlay.get(name);
    if (local != null) {
      return Optional.of(local);
    }
    return cache.computeIfAbsent(name, this::load);
  }

  boolean exists(String name) {
    return find(name).isPresent();
  }

  /// Whether `type` equals `ancestor` or inherits from it; unknown classes break the chain.
  boolean isAssignable(String type, String ancestor) {
    if (type.equals(ancestor) || "java/lang/Object".equals(ancestor)) {
      return true;
    }
    return ancestors(type).contains(ancestor);
  }

  /// Every known supertype, classes first, then interfaces, breadth first.
  Set<String> ancestors(String type) {
    var seen = new LinkedHashSet<String>();
    var queue = new ArrayDeque<String>();
    queue.add(type);
    while (!queue.isEmpty()) {
      var info = find(queue.poll());
      if (info.isEmpty()) {
        continue;
      }
      var supers = new ArrayList<String>();
      if (info.get().superName() != null) {
        supers.add(info.get().superName());
      }
      supers.addAll(info.get().interfaces());
      for (var s : supers) {
        if (seen.add(s)) {
          queue.add(s);
        }
      }
    }
    return seen;
  }

  /// Resolves a method the way the JVM does: superclass chain first, then superinterfaces.
  Lookup<Member> resolveMethod(String owner, String name, String descriptor) {
    var unknown = new String[1];
    for (var type : hierarchy(owner, unknown)) {
      var hit = find(type).flatMap(i -> i.method(name, descriptor));
      if (hit.isPresent()) {
        return Lookup.found(hit.get());
      }
    }
    return unknown[0] == null ? Lookup.missing() : Lookup.unknown(unknown[0]);
  }

  Lookup<Member> resolveField(String owner, String name, String descriptor) {
    var unknown = new String[1];
    for (var type : hierarchy(owner, unknown)) {
      var hit = find(type).flatMap(i -> i.field(name, descriptor));
      if (hit.isPresent()) {
        return Lookup.found(hit.get());
      }
    }
    return unknown[0] == null ? Lookup.missing() : Lookup.unknown(unknown[0]);
  }

  /// All methods with this name visible from `owner`, nearest first.
  List<Member> methodsNamed(String owner, String name) {
    var result = new ArrayList<Member>();
    for (var type : hierarchy(owner, new String[1])) {
      find(type)
          .ifPresent(
              i -> i.methods().stream().filter(m -> m.name().equals(name)).forEach(result::add));
    }
    return result;
  }

  List<String> hierarchy(String owner, String[] firstUnknown) {
    var order = new ArrayList<String>();
    var interfaces = new LinkedHashSet<String>();
    var current = owner;
    var visited = new HashSet<String>();
    while (current != null && visited.add(current)) {
      var info = find(current);
      if (info.isEmpty()) {
        if (firstUnknown[0] == null) {
          firstUnknown[0] = current;
        }
        break;
      }
      order.add(current);
      interfaces.addAll(info.get().interfaces());
      current = info.get().superName();
    }
    var queue = new ArrayDeque<>(interfaces);
    var seenInterfaces = new LinkedHashSet<String>();
    while (!queue.isEmpty()) {
      var next = queue.poll();
      if (!seenInterfaces.add(next)) {
        continue;
      }
      var info = find(next);
      if (info.isEmpty()) {
        if (firstUnknown[0] == null) {
          firstUnknown[0] = next;
        }
        continue;
      }
      queue.addAll(info.get().interfaces());
    }
    order.addAll(seenInterfaces);
    if (!order.contains("java/lang/Object")) {
      order.add("java/lang/Object");
    }
    return order;
  }

  private Optional<ClassInfo> load(String name) {
    var resource = name + ".class";
    try {
      for (var directory : directories) {
        var file = directory.resolve(resource);
        if (Files.isRegularFile(file)) {
          try (var in = Files.newInputStream(file)) {
            return Optional.of(read(in));
          }
        }
      }
      for (var jar : jars) {
        var entry = jar.getEntry(resource);
        if (entry != null) {
          try (var in = jar.getInputStream(entry)) {
            return Optional.of(read(in));
          }
        }
      }
      return loadFromJdk(name, resource);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + resource, e);
    }
  }

  private Optional<ClassInfo> loadFromJdk(String name, String resource) throws IOException {
    var slash = name.lastIndexOf('/');
    if (slash < 0) {
      return Optional.empty();
    }
    var packageName = name.substring(0, slash).replace('/', '.');
    var modules =
        jdkModulesByPackage.computeIfAbsent(
            packageName,
            p -> {
              var dir = jrt.getPath("/packages", p);
              if (!Files.isDirectory(dir)) {
                return List.of();
              }
              try (var list = Files.list(dir)) {
                return list.map(m -> m.getFileName().toString()).toList();
              } catch (IOException e) {
                throw new UncheckedIOException(e);
              }
            });
    for (var module : modules) {
      var file = jrt.getPath("/modules", module, resource);
      if (Files.isRegularFile(file)) {
        try (var in = Files.newInputStream(file)) {
          return Optional.of(read(in));
        }
      }
    }
    return Optional.empty();
  }

  private static ClassInfo read(InputStream in) throws IOException {
    var node = new ClassNode();
    new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
    return ClassInfo.of(node);
  }

  @Override
  public void close() throws IOException {
    for (var jar : jars) {
      jar.close();
    }
  }
}
