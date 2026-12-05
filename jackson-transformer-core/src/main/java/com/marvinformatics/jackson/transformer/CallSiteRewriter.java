package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.ClassIndex.Member;
import com.marvinformatics.jackson.transformer.MappingRules.MethodRule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/// Fixes member references whose name or signature changed between Jackson majors, after the
/// package and type remap already ran.
final class CallSiteRewriter {

  private static final String OBJECT_MAPPER = "tools/jackson/databind/ObjectMapper";
  private static final String JSON_MAPPER = "tools/jackson/databind/json/JsonMapper";
  private static final String JSON_MAPPER_BUILDER =
      "tools/jackson/databind/json/JsonMapper$Builder";

  private static final String ITERATOR = "java/util/Iterator";
  private static final String URL = "java/net/URL";
  private static final String INPUT_STREAM = "java/io/InputStream";
  private static final Set<String> URL_READS = Set.of("readTree", "readValue", "readValues");
  private static final Set<String> COLLECTIONS =
      Set.of("java/util/Collection", "java/util/Set", "java/util/List", "java/lang/Iterable");

  private final ClassIndex index;
  private final MappingRules rules;
  private final Direction direction;
  private final boolean jackson2Defaults;
  private final Map<String, Boolean> managed = new HashMap<>();
  private final List<String> notes = new ArrayList<>();
  private final MapperMutators mutators;
  private int rewrites;

  CallSiteRewriter(
      ClassIndex index, MappingRules rules, Direction direction, boolean jackson2Defaults) {
    this.index = index;
    this.rules = rules;
    this.direction = direction;
    this.jackson2Defaults = jackson2Defaults;
    this.mutators = new MapperMutators(index, rules.rebuilds(), notes);
  }

  List<String> notes() {
    return notes;
  }

  int rewrites() {
    return rewrites + mutators.rewrites();
  }

  void renameOverrides(ClassNode node) {
    for (var method : node.methods) {
      if ((method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0
          || method.name.startsWith("<")) {
        continue;
      }
      for (var rule : rules.methods()) {
        if (rule.hasAdapter()
            || !rule.matches(method.name, method.desc)
            || node.name.equals(rule.owner())
            || !index.isAssignable(node.name, rule.owner())) {
          continue;
        }
        var original = inherited(node, method.name, method.desc);
        if (original.isPresent() && !original.get().isFinal()) {
          continue;
        }
        var newDescriptor = rule.newDescriptor() == null ? method.desc : rule.newDescriptor();
        var replacement = inherited(node, rule.newName(), newDescriptor);
        if (replacement.isPresent() && !replacement.get().isFinal()) {
          method.name = rule.newName();
          method.desc = newDescriptor;
          rewrites++;
          break;
        }
      }
    }
  }

  void rewriteCallSites(ClassNode node) {
    for (var method : List.copyOf(node.methods)) {
      if (method.instructions == null) {
        continue;
      }
      mutators.rewrite(node, method);
      for (var insn : method.instructions.toArray()) {
        if (insn instanceof MethodInsnNode call) {
          rewriteCall(node, method, call);
        } else if (insn instanceof FieldInsnNode field) {
          rewriteField(field);
        } else if (insn instanceof InvokeDynamicInsnNode indy) {
          rewriteHandles(indy);
        }
      }
    }
  }

  private void rewriteCall(ClassNode node, MethodNode method, MethodInsnNode call) {
    if (!isManaged(call.owner)) {
      return;
    }
    if ("<init>".equals(call.name)) {
      rewriteConstructor(node, method, call);
      return;
    }
    var lookup = index.resolveMethod(call.owner, call.name, call.desc);
    if (lookup.isFound() || lookup.isUnknown()) {
      return;
    }
    var rule = findRule(call.owner, call.name, call.desc);
    if (rule.isPresent()) {
      var r = rule.get();
      var then = nextReal(call);
      if (r.removesThen() && !isThen(r, then)) {
        collectIterator(node, method, call, r);
        return;
      }
      call.name = r.newName();
      if (r.newDescriptor() != null) {
        call.desc = r.newDescriptor();
      }
      rewrites++;
      if (r.removesThen()) {
        method.instructions.remove(then);
        return;
      }
      if (r.hasAdapter()) {
        var itf = index.find(r.thenOwner()).map(ClassIndex.ClassInfo::isInterface).orElse(true);
        method.instructions.insert(
            call,
            new MethodInsnNode(
                itf ? Opcodes.INVOKEINTERFACE : Opcodes.INVOKEVIRTUAL,
                r.thenOwner(),
                r.thenName(),
                r.thenDescriptor(),
                itf));
        return;
      }
      if (index.resolveMethod(call.owner, call.name, call.desc).isFound()) {
        return;
      }
    }
    if (readFromUrl(node, method, call)) {
      return;
    }
    var next = nextReal(call);
    var popsResult = next != null && next.getOpcode() == Opcodes.POP;
    compatible(
            call.owner,
            call.name,
            call.desc,
            call.getOpcode() == Opcodes.INVOKESTATIC,
            true,
            popsResult)
        .ifPresent(candidate -> adaptReturn(method, call, candidate.descriptor(), next));
  }

  /// Jackson 3 dropped the `URL` overloads of `readTree`, `readValue` and `readValues`; the call
  /// goes through a helper that opens the stream, and closes it unless the result reads lazily.
  private boolean readFromUrl(ClassNode node, MethodNode method, MethodInsnNode call) {
    var arguments = Type.getArgumentTypes(call.desc);
    if (!URL_READS.contains(call.name)
        || call.getOpcode() == Opcodes.INVOKESTATIC
        || (node.access & Opcodes.ACC_INTERFACE) != 0
        || arguments.length == 0
        || !URL.equals(arguments[0].getInternalName())) {
      return false;
    }
    arguments[0] = Type.getObjectType(INPUT_STREAM);
    var streamDescriptor = Type.getMethodDescriptor(Type.getReturnType(call.desc), arguments);
    if (!index.resolveMethod(call.owner, call.name, streamDescriptor).isFound()) {
      return false;
    }
    var helper =
        UrlReadHelper.create(node, call, streamDescriptor, !"readValues".equals(call.name));
    method.instructions.set(
        call, new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, helper.name, helper.desc, false));
    rewrites++;
    return true;
  }

  /// Jackson 3 returns a collection where Jackson 2 returns an iterator; a call used as a
  // collection
  /// gets the iterator copied into an unmodifiable one by a helper added to the calling class.
  private void collectIterator(
      ClassNode node, MethodNode method, MethodInsnNode call, MethodRule rule) {
    var collection = Type.getReturnType(call.desc);
    if (rule.newDescriptor() == null
        || !ITERATOR.equals(Type.getReturnType(rule.newDescriptor()).getInternalName())
        || !COLLECTIONS.contains(collection.getInternalName())) {
      return;
    }
    var helper = collector(node, collection);
    call.name = rule.newName();
    call.desc = rule.newDescriptor();
    method.instructions.insert(
        call,
        new MethodInsnNode(
            Opcodes.INVOKESTATIC,
            node.name,
            helper.name,
            helper.desc,
            (node.access & Opcodes.ACC_INTERFACE) != 0));
    rewrites++;
  }

  private static MethodNode collector(ClassNode node, Type collection) {
    var isSet = "java/util/Set".equals(collection.getInternalName());
    var name = isSet ? "jackson$toSet" : "jackson$toList";
    var descriptor = "(L" + ITERATOR + ";)" + collection.getDescriptor();
    for (var existing : node.methods) {
      if (existing.name.equals(name) && existing.desc.equals(descriptor)) {
        return existing;
      }
    }
    var helper =
        new MethodNode(
            Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
            name,
            descriptor,
            null,
            null);
    if (isSet) {
      helper.visitTypeInsn(Opcodes.NEW, "java/util/LinkedHashSet");
      helper.visitInsn(Opcodes.DUP);
    }
    helper.visitVarInsn(Opcodes.ALOAD, 0);
    helper.visitInsn(Opcodes.ICONST_0);
    helper.visitMethodInsn(
        Opcodes.INVOKESTATIC,
        "java/util/Spliterators",
        "spliteratorUnknownSize",
        "(L" + ITERATOR + ";I)Ljava/util/Spliterator;",
        false);
    helper.visitInsn(Opcodes.ICONST_0);
    helper.visitMethodInsn(
        Opcodes.INVOKESTATIC,
        "java/util/stream/StreamSupport",
        "stream",
        "(Ljava/util/Spliterator;Z)Ljava/util/stream/Stream;",
        false);
    helper.visitMethodInsn(
        Opcodes.INVOKESTATIC,
        "java/util/stream/Collectors",
        "toList",
        "()Ljava/util/stream/Collector;",
        false);
    helper.visitMethodInsn(
        Opcodes.INVOKEINTERFACE,
        "java/util/stream/Stream",
        "collect",
        "(Ljava/util/stream/Collector;)Ljava/lang/Object;",
        true);
    if (isSet) {
      helper.visitTypeInsn(Opcodes.CHECKCAST, "java/util/Collection");
      helper.visitMethodInsn(
          Opcodes.INVOKESPECIAL,
          "java/util/LinkedHashSet",
          "<init>",
          "(Ljava/util/Collection;)V",
          false);
      helper.visitMethodInsn(
          Opcodes.INVOKESTATIC,
          "java/util/Collections",
          "unmodifiableSet",
          "(Ljava/util/Set;)Ljava/util/Set;",
          false);
    } else {
      helper.visitTypeInsn(Opcodes.CHECKCAST, "java/util/List");
      helper.visitMethodInsn(
          Opcodes.INVOKESTATIC,
          "java/util/Collections",
          "unmodifiableList",
          "(Ljava/util/List;)Ljava/util/List;",
          false);
    }
    helper.visitInsn(Opcodes.ARETURN);
    node.methods.add(helper);
    return helper;
  }

  private void adaptReturn(
      MethodNode method, MethodInsnNode call, String descriptor, AbstractInsnNode next) {
    var oldReturn = Type.getReturnType(call.desc);
    var newReturn = Type.getReturnType(descriptor);
    call.desc = descriptor;
    rewrites++;
    if (oldReturn.getSort() == Type.VOID && newReturn.getSort() != Type.VOID) {
      method.instructions.insert(
          call, new InsnNode(newReturn.getSize() == 2 ? Opcodes.POP2 : Opcodes.POP));
    } else if (oldReturn.getSort() != Type.VOID && newReturn.getSort() == Type.VOID) {
      method.instructions.remove(next);
    } else if (!oldReturn.equals(newReturn) && !assignable(newReturn, oldReturn)) {
      method.instructions.insert(
          call, new TypeInsnNode(Opcodes.CHECKCAST, oldReturn.getInternalName()));
    }
  }

  private static boolean isThen(MappingRules.MethodRule rule, AbstractInsnNode insn) {
    return insn instanceof MethodInsnNode call
        && call.name.equals(rule.thenName())
        && call.desc.equals(rule.thenDescriptor());
  }

  private static AbstractInsnNode nextReal(AbstractInsnNode insn) {
    var next = insn.getNext();
    while (next != null && next.getOpcode() < 0) {
      next = next.getNext();
    }
    return next;
  }

  private void rewriteConstructor(ClassNode node, MethodNode method, MethodInsnNode call) {
    if (direction == Direction.TO_JACKSON_3
        && OBJECT_MAPPER.equals(call.owner)
        && "()V".equals(call.desc)
        && isNewDupInit(call)) {
      if (jackson2Defaults) {
        var dup = previousReal(call);
        var newInsn = previousReal(dup);
        method.instructions.remove(newInsn);
        method.instructions.remove(dup);
        method.instructions.insertBefore(
            call,
            new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                JSON_MAPPER,
                "builderWithJackson2Defaults",
                "()L" + JSON_MAPPER_BUILDER + ";",
                false));
        method.instructions.set(
            call,
            new MethodInsnNode(
                Opcodes.INVOKEVIRTUAL,
                JSON_MAPPER_BUILDER,
                "build",
                "()L" + OBJECT_MAPPER + ";",
                false));
        rewrites++;
      } else {
        notes.add(
            node.name.replace('/', '.')
                + "."
                + method.name
                + " creates new ObjectMapper(); Jackson 3 defaults differ (see --jackson2-defaults)");
      }
      return;
    }
    if (index.resolveMethod(call.owner, call.name, call.desc).isFound()
        || !index.exists(call.owner)) {
      return;
    }
    compatible(call.owner, call.name, call.desc, false, false, false)
        .ifPresent(
            candidate -> {
              call.desc = candidate.descriptor();
              rewrites++;
            });
  }

  private boolean isNewDupInit(MethodInsnNode call) {
    var dup = previousReal(call);
    if (dup == null || dup.getOpcode() != Opcodes.DUP) {
      return false;
    }
    var newInsn = previousReal(dup);
    return newInsn instanceof TypeInsnNode type
        && type.getOpcode() == Opcodes.NEW
        && OBJECT_MAPPER.equals(type.desc);
  }

  private static AbstractInsnNode previousReal(AbstractInsnNode insn) {
    var previous = insn.getPrevious();
    while (previous != null && previous.getOpcode() < 0) {
      previous = previous.getPrevious();
    }
    return previous;
  }

  private void rewriteField(FieldInsnNode field) {
    if (!isManaged(field.owner)) {
      return;
    }
    var lookup = index.resolveField(field.owner, field.name, field.desc);
    if (lookup.isFound() || lookup.isUnknown()) {
      return;
    }
    for (var rule : rules.fields()) {
      if (rule.name().equals(field.name) && index.isAssignable(field.owner, rule.owner())) {
        field.owner = rule.newOwner();
        field.name = rule.newName();
        rewrites++;
        return;
      }
    }
  }

  private void rewriteHandles(InvokeDynamicInsnNode indy) {
    for (var i = 0; i < indy.bsmArgs.length; i++) {
      if (!(indy.bsmArgs[i] instanceof Handle handle)
          || handle.getTag() < Opcodes.H_INVOKEVIRTUAL
          || handle.getTag() == Opcodes.H_NEWINVOKESPECIAL
          || !isManaged(handle.getOwner())) {
        continue;
      }
      var lookup = index.resolveMethod(handle.getOwner(), handle.getName(), handle.getDesc());
      if (lookup.isFound() || lookup.isUnknown()) {
        continue;
      }
      var rule = findRule(handle.getOwner(), handle.getName(), handle.getDesc());
      if (rule.isPresent() && !rule.get().hasAdapter()) {
        var descriptor =
            rule.get().newDescriptor() == null ? handle.getDesc() : rule.get().newDescriptor();
        indy.bsmArgs[i] =
            new Handle(
                handle.getTag(),
                handle.getOwner(),
                rule.get().newName(),
                descriptor,
                handle.isInterface());
        rewrites++;
      }
    }
  }

  private Optional<MethodRule> findRule(String owner, String name, String descriptor) {
    return rules.methods().stream()
        .filter(r -> r.matches(name, descriptor) && index.isAssignable(owner, r.owner()))
        .findFirst();
  }

  private Optional<Member> inherited(ClassNode node, String name, String descriptor) {
    var supers = new ArrayList<String>();
    if (node.superName != null) {
      supers.add(node.superName);
    }
    supers.addAll(node.interfaces);
    for (var type : supers) {
      var lookup = index.resolveMethod(type, name, descriptor);
      if (lookup.isFound()) {
        return Optional.of(lookup.value());
      }
    }
    return Optional.empty();
  }

  /// A single overload the original call can bind to unchanged: same arity, wider parameters, a
  /// narrower return type, or a return value where the call expected none.
  private Optional<Member> compatible(
      String owner,
      String name,
      String descriptor,
      boolean isStatic,
      boolean inherit,
      boolean popsResult) {
    var arguments = Type.getArgumentTypes(descriptor);
    var returnType = Type.getReturnType(descriptor);
    var candidates = new LinkedHashMap<String, Member>();
    var members =
        inherit
            ? index.methodsNamed(owner, name)
            : index
                .find(owner)
                .map(i -> i.methods().stream().filter(m -> m.name().equals(name)).toList())
                .orElse(List.of());
    for (var member : members) {
      if (member.isStatic() != isStatic
          || (member.isPrivate() && !member.owner().equals(owner))
          || candidates.containsKey(member.descriptor())) {
        continue;
      }
      var candidateArguments = Type.getArgumentTypes(member.descriptor());
      if (candidateArguments.length != arguments.length) {
        continue;
      }
      var fits = true;
      for (var i = 0; i < arguments.length && fits; i++) {
        fits = assignable(arguments[i], candidateArguments[i]);
      }
      var candidateReturn = Type.getReturnType(member.descriptor());
      if (fits && returnFits(returnType, candidateReturn, popsResult)) {
        candidates.put(member.descriptor(), member);
      }
    }
    return candidates.size() == 1 ? candidates.values().stream().findFirst() : Optional.empty();
  }

  private boolean returnFits(Type expected, Type candidate, boolean popsResult) {
    if (expected.getSort() == Type.VOID || expected.equals(candidate)) {
      return true;
    }
    if (candidate.getSort() == Type.VOID) {
      return popsResult && expected.getSize() == 1;
    }
    return expected.getSort() == Type.OBJECT
        && candidate.getSort() == Type.OBJECT
        && (assignable(candidate, expected) || assignable(expected, candidate));
  }

  private boolean assignable(Type from, Type to) {
    if (from.equals(to)) {
      return true;
    }
    if (from.getSort() != Type.OBJECT || to.getSort() != Type.OBJECT) {
      return to.getSort() == Type.OBJECT
          && "java/lang/Object".equals(to.getInternalName())
          && from.getSort() == Type.ARRAY;
    }
    return index.isAssignable(from.getInternalName(), to.getInternalName());
  }

  private boolean isManaged(String owner) {
    return managed.computeIfAbsent(
        owner,
        o ->
            direction.isTargetJackson(o)
                || (index.isOverlay(o)
                    && index.ancestors(o).stream().anyMatch(direction::isTargetJackson)));
  }
}
