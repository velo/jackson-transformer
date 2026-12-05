package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.ClassIndex.Lookup;
import com.marvinformatics.jackson.transformer.LinkProblem.Kind;
import com.marvinformatics.jackson.transformer.LinkProblem.Severity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

/// Resolves every Jackson reference of the transformed classes against the target classpath.
final class LinkChecker {

  private final ClassIndex index;
  private final Direction direction;
  private final Predicate<String> excluded;

  LinkChecker(ClassIndex index, Direction direction, Predicate<String> excluded) {
    this.index = index;
    this.direction = direction;
    this.excluded = excluded;
  }

  List<LinkProblem> check(ClassNode node) {
    var problems = new LinkedHashSet<LinkProblem>();
    var sink = new Sink(node.name, problems);
    checkTypes(node, sink);
    checkInheritance(node, sink);
    for (var method : node.methods) {
      checkInstructions(method, sink.at(method.name + method.desc));
    }
    var result = new ArrayList<>(problems);
    if (excluded.test(node.name.replace('/', '.'))) {
      result.replaceAll(LinkProblem::downgraded);
    }
    return result;
  }

  private record Sink(String className, String location, Set<LinkProblem> problems) {
    Sink(String className, Set<LinkProblem> problems) {
      this(className, null, problems);
    }

    Sink at(String location) {
      return new Sink(className, location, problems);
    }

    void add(Severity severity, Kind kind, String reference) {
      problems.add(new LinkProblem(severity, kind, className, location, reference));
    }
  }

  private void checkTypes(ClassNode node, Sink sink) {
    var types = new LinkedHashSet<String>();
    if (node.superName != null) {
      types.add(node.superName);
    }
    types.addAll(node.interfaces);
    annotations(node.visibleAnnotations, types);
    annotations(node.invisibleAnnotations, types);
    for (var field : node.fields) {
      descriptorTypes(field.desc, types);
      annotations(field.visibleAnnotations, types);
      annotations(field.invisibleAnnotations, types);
    }
    for (var method : node.methods) {
      descriptorTypes(method.desc, types);
      if (method.exceptions != null) {
        types.addAll(method.exceptions);
      }
      annotations(method.visibleAnnotations, types);
      annotations(method.invisibleAnnotations, types);
      if (method.visibleParameterAnnotations != null) {
        for (var parameter : method.visibleParameterAnnotations) {
          annotations(parameter, types);
        }
      }
      if (method.annotationDefault != null) {
        annotationValue(method.annotationDefault, types);
      }
      if (method.tryCatchBlocks != null) {
        method.tryCatchBlocks.stream().filter(t -> t.type != null).forEach(t -> types.add(t.type));
      }
      if (method.instructions != null) {
        for (var insn : method.instructions) {
          if (insn instanceof TypeInsnNode type) {
            descriptorTypes(Type.getObjectType(type.desc).getDescriptor(), types);
          } else if (insn instanceof MultiANewArrayInsnNode array) {
            descriptorTypes(array.desc, types);
          } else if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Type t) {
            descriptorTypes(t.getDescriptor(), types);
          }
        }
      }
    }
    for (var type : types) {
      checkType(type, sink);
    }
  }

  private void checkType(String type, Sink sink) {
    if (direction.isSourceJackson(type)) {
      sink.add(Severity.ERROR, Kind.LEFTOVER_REFERENCE, type.replace('/', '.'));
    } else if (direction.isTargetJackson(type) && !index.exists(type)) {
      sink.add(Severity.ERROR, Kind.MISSING_CLASS, type.replace('/', '.'));
    }
  }

  private void checkInstructions(MethodNode method, Sink sink) {
    if (method.instructions == null) {
      return;
    }
    for (var insn : method.instructions) {
      if (insn instanceof MethodInsnNode call) {
        checkOwner(call.owner, call.desc, sink);
        checkMethod(call.owner, call.name, call.desc, sink);
      } else if (insn instanceof FieldInsnNode field) {
        checkOwner(field.owner, field.desc, sink);
        checkField(field.owner, field.name, field.desc, sink);
      } else if (insn instanceof InvokeDynamicInsnNode indy) {
        descriptorTypes(indy.desc, new HashSet<>()).forEach(t -> checkType(t, sink));
        for (var arg : indy.bsmArgs) {
          if (arg instanceof Handle handle && handle.getTag() >= Opcodes.H_INVOKEVIRTUAL) {
            checkOwner(handle.getOwner(), handle.getDesc(), sink);
            checkMethod(handle.getOwner(), handle.getName(), handle.getDesc(), sink);
          }
        }
      }
    }
  }

  private void checkOwner(String owner, String descriptor, Sink sink) {
    if (!owner.startsWith("[")) {
      checkType(owner, sink);
    }
    descriptorTypes(descriptor, new HashSet<>()).forEach(t -> checkType(t, sink));
  }

  private void checkMethod(String owner, String name, String descriptor, Sink sink) {
    if (owner.startsWith("[") || !isChecked(owner)) {
      return;
    }
    var reference = owner.replace('/', '.') + "." + name + descriptor;
    if ("<init>".equals(name)) {
      var info = index.find(owner);
      if (info.isPresent() && info.get().method(name, descriptor).isEmpty()) {
        sink.add(Severity.ERROR, Kind.MISSING_METHOD, reference);
      }
      return;
    }
    addProblemIfUnresolved(
        index.resolveMethod(owner, name, descriptor), owner, reference, Kind.MISSING_METHOD, sink);
  }

  private void checkField(String owner, String name, String descriptor, Sink sink) {
    if (!isChecked(owner)) {
      return;
    }
    var reference = owner.replace('/', '.') + "." + name + ":" + descriptor;
    addProblemIfUnresolved(
        index.resolveField(owner, name, descriptor), owner, reference, Kind.MISSING_FIELD, sink);
  }

  private void addProblemIfUnresolved(
      Lookup<?> lookup, String owner, String reference, Kind missingKind, Sink sink) {
    if (lookup.isUnknown()) {
      sink.add(
          Severity.WARNING,
          Kind.UNVERIFIABLE,
          reference + " (" + lookup.unknownClass().replace('/', '.') + ")");
    } else if (!lookup.isFound() && index.exists(owner)) {
      sink.add(Severity.ERROR, missingKind, reference);
    }
  }

  private boolean isChecked(String owner) {
    return direction.isTargetJackson(owner) || inheritsJackson(owner);
  }

  private boolean inheritsJackson(String owner) {
    return index.isOverlay(owner)
        && index.ancestors(owner).stream().anyMatch(direction::isTargetJackson);
  }

  private void checkInheritance(ClassNode node, Sink sink) {
    if (!inheritsJackson(node.name)) {
      return;
    }
    var unknown = new String[1];
    var hierarchy = index.hierarchy(node.name, unknown);
    for (var method : node.methods) {
      if ((method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0
          || method.name.startsWith("<")) {
        continue;
      }
      for (var type : hierarchy.subList(1, hierarchy.size())) {
        if (!direction.isTargetJackson(type)) {
          continue;
        }
        var inherited = index.find(type).flatMap(i -> i.method(method.name, method.desc));
        if (inherited.isPresent() && inherited.get().isFinal() && !inherited.get().isPrivate()) {
          sink.at(method.name + method.desc)
              .add(
                  Severity.ERROR,
                  Kind.OVERRIDES_FINAL,
                  type.replace('/', '.') + "." + method.name + method.desc);
        }
      }
    }
    if (unknown[0] != null || (node.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE)) != 0) {
      return;
    }
    for (var type : hierarchy) {
      if (!direction.isTargetJackson(type)) {
        continue;
      }
      for (var member : index.find(type).map(ClassIndex.ClassInfo::methods).orElse(List.of())) {
        if (!member.isAbstract()) {
          continue;
        }
        var implementation = implementation(hierarchy, member);
        if (!implementation) {
          sink.add(
              Severity.ERROR,
              Kind.UNIMPLEMENTED_ABSTRACT,
              type.replace('/', '.') + "." + member.name() + member.descriptor());
        }
      }
    }
  }

  private boolean implementation(List<String> hierarchy, ClassIndex.Member abstractMember) {
    for (var type : hierarchy) {
      var hit =
          index
              .find(type)
              .flatMap(i -> i.method(abstractMember.name(), abstractMember.descriptor()));
      if (hit.isPresent() && !hit.get().isAbstract()) {
        return true;
      }
    }
    return false;
  }

  private static void annotations(List<AnnotationNode> annotations, Set<String> types) {
    if (annotations == null) {
      return;
    }
    for (var annotation : annotations) {
      descriptorTypes(annotation.desc, types);
      if (annotation.values != null) {
        for (var i = 1; i < annotation.values.size(); i += 2) {
          annotationValue(annotation.values.get(i), types);
        }
      }
    }
  }

  private static void annotationValue(Object value, Set<String> types) {
    if (value instanceof Type type) {
      descriptorTypes(type.getDescriptor(), types);
    } else if (value instanceof String[] enumValue) {
      descriptorTypes(enumValue[0], types);
    } else if (value instanceof AnnotationNode nested) {
      annotations(List.of(nested), types);
    } else if (value instanceof List<?> list) {
      list.forEach(v -> annotationValue(v, types));
    }
  }

  private static Set<String> descriptorTypes(String descriptor, Set<String> types) {
    var i = 0;
    while ((i = descriptor.indexOf('L', i)) >= 0) {
      var end = descriptor.indexOf(';', i);
      if (end < 0) {
        break;
      }
      types.add(descriptor.substring(i + 1, end));
      i = end + 1;
    }
    return types;
  }
}
