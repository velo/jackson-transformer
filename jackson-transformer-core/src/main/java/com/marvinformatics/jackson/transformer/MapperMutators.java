package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.MappingRules.RebuildRule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

/// Rewrites `mapper.registerModule(m)` and the other Jackson 2 mapper mutators to
/// `mapper = mapper.rebuild().addModule(m).build()`, since a Jackson 3 mapper is immutable.
///
/// The new mapper is stored back into the local variable or field the receiver was read from.
/// A `final` field of the same class loses `final`. A receiver that is a method parameter, a
/// `final` field of another class, or anything else that cannot be reassigned is left alone, so the
/// link check reports it.
final class MapperMutators {

  private static final String MAPPER = "tools/jackson/databind/ObjectMapper";
  private static final String BUILDER = "tools/jackson/databind/cfg/MapperBuilder";
  private static final String INCLUDE = "com/fasterxml/jackson/annotation/JsonInclude$Include";
  private static final String INCLUSION = "com/fasterxml/jackson/annotation/JsonInclude$Value";
  private static final String INCLUSION_RULE = "changeDefaultPropertyInclusion";

  private final ClassIndex index;
  private final List<RebuildRule> rules;
  private final List<String> notes;
  private int rewrites;

  MapperMutators(ClassIndex index, List<RebuildRule> rules, List<String> notes) {
    this.index = index;
    this.rules = rules;
    this.notes = notes;
  }

  int rewrites() {
    return rewrites;
  }

  /// Where the rewritten call stores the new mapper; `NONE` when the receiver was a fresh mapper.
  private sealed interface Target {
    record Local(int slot) implements Target {}

    record ThisField(FieldInsnNode field) implements Target {}

    record StaticField(FieldInsnNode field) implements Target {}

    record None() implements Target {}
  }

  /// One builder call: all arguments at once (`argument` -1), or one argument, wrapped into a
  /// one-element array when `wrap` is set.
  private record Step(String descriptor, int argument, Type wrap) {}

  private record Plan(MethodInsnNode call, RebuildRule rule, Target target, List<Step> steps) {}

  void rewrite(ClassNode node, MethodNode method) {
    if (rules.isEmpty()
        || method.instructions == null
        || method.instructions.size() == 0
        || (node.access & Opcodes.ACC_INTERFACE) != 0) {
      return;
    }
    var candidates = new ArrayList<MethodInsnNode>();
    for (var insn : method.instructions) {
      if (insn instanceof MethodInsnNode call
          && call.getOpcode() == Opcodes.INVOKEVIRTUAL
          && rule(call).isPresent()
          && missing(call)) {
        candidates.add(call);
      }
    }
    if (candidates.isEmpty()) {
      return;
    }
    Frame<SourceValue>[] frames;
    try {
      frames = new Analyzer<>(new SourceInterpreter()).analyze(node.name, method);
    } catch (AnalyzerException e) {
      notes.add(where(node, method) + " could not be analysed for mapper mutators: " + e);
      return;
    }
    var plans = new ArrayList<Plan>();
    var targets = new HashMap<AbstractInsnNode, Target>();
    for (var call : candidates) {
      var rule = rule(call).orElseThrow();
      var steps = steps(node, rule, Type.getArgumentTypes(call.desc));
      if (steps.isEmpty()) {
        continue;
      }
      var frame = frames[method.instructions.indexOf(call)];
      var arguments = Type.getArgumentTypes(call.desc).length;
      var receiver = frame.getStack(frame.getStackSize() - arguments - 1);
      var target = target(node, method, frames, receiver, targets, call);
      if (target.isEmpty()) {
        notes.add(
            where(node, method)
                + " calls "
                + call.name
                + " on a mapper it cannot reassign; Jackson 3 mappers are immutable");
        continue;
      }
      targets.put(call, target.get());
      plans.add(new Plan(call, rule, target.get(), steps.get()));
    }
    plans.forEach(plan -> apply(node, method, plan));
  }

  private boolean missing(MethodInsnNode call) {
    var lookup = index.resolveMethod(call.owner, call.name, call.desc);
    return !lookup.isFound() && !lookup.isUnknown();
  }

  private Optional<RebuildRule> rule(MethodInsnNode call) {
    return rules.stream()
        .filter(r -> r.name().equals(call.name) && index.isAssignable(call.owner, r.owner()))
        .findFirst();
  }

  private Optional<Target> target(
      ClassNode node,
      MethodNode method,
      Frame<SourceValue>[] frames,
      SourceValue receiver,
      Map<AbstractInsnNode, Target> planned,
      MethodInsnNode call) {
    if (receiver.insns.size() != 1) {
      return Optional.empty();
    }
    var source = receiver.insns.iterator().next();
    if (source.getOpcode() == Opcodes.DUP) {
      var frame = frames[method.instructions.indexOf(source)];
      var duplicated = frame.getStack(frame.getStackSize() - 1);
      if (duplicated.insns.size() == 1
          && duplicated.insns.iterator().next().getOpcode() == Opcodes.NEW) {
        return Optional.of(new Target.None());
      }
    }
    var isStatic = (method.access & Opcodes.ACC_STATIC) != 0;
    if (source instanceof VarInsnNode load && load.getOpcode() == Opcodes.ALOAD) {
      var parameters = isStatic ? 0 : 1;
      for (var argument : Type.getArgumentTypes(method.desc)) {
        parameters += argument.getSize();
      }
      return load.var < parameters ? Optional.empty() : Optional.of(new Target.Local(load.var));
    }
    if (source instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD) {
      var frame = frames[method.instructions.indexOf(field)];
      var owner = frame.getStack(frame.getStackSize() - 1);
      var loadsThis =
          !isStatic
              && owner.insns.size() == 1
              && owner.insns.iterator().next() instanceof VarInsnNode load
              && load.getOpcode() == Opcodes.ALOAD
              && load.var == 0;
      return loadsThis && assignable(node, field)
          ? Optional.of(new Target.ThisField(field))
          : Optional.empty();
    }
    if (source instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETSTATIC) {
      return assignable(node, field)
          ? Optional.of(new Target.StaticField(field))
          : Optional.empty();
    }
    if (planned.containsKey(source)) {
      return Optional.of(planned.get(source));
    }
    if (source instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW) {
      return Optional.of(new Target.None());
    }
    var next = call.getNext();
    while (next != null && next.getOpcode() < 0) {
      next = next.getNext();
    }
    if (source instanceof MethodInsnNode && next != null && next.getOpcode() != Opcodes.POP) {
      notes.add(
          where(node, method)
              + " calls "
              + call.name
              + " on a mapper returned by a method; the rewrite configures a copy, the original"
              + " instance keeps its configuration");
      return Optional.of(new Target.None());
    }
    return Optional.empty();
  }

  private boolean assignable(ClassNode node, FieldInsnNode field) {
    var lookup = index.resolveField(field.owner, field.name, field.desc);
    if (!lookup.isFound()) {
      return false;
    }
    var member = lookup.value();
    return !member.isFinal() || member.owner().equals(node.name);
  }

  /// A `final` field of this class assigned outside its initializer loses `final`, the only way
  /// the JVM lets the rebuilt mapper be stored there.
  private void unfinal(ClassNode node, MethodNode method, FieldInsnNode field) {
    var initializer = field.getOpcode() == Opcodes.PUTSTATIC ? "<clinit>" : "<init>";
    if (!field.owner.equals(node.name) || method.name.equals(initializer)) {
      return;
    }
    for (var declared : node.fields) {
      if (declared.name.equals(field.name)
          && declared.desc.equals(field.desc)
          && (declared.access & Opcodes.ACC_FINAL) != 0) {
        declared.access &= ~Opcodes.ACC_FINAL;
        notes.add(
            where(node, method)
                + " reassigns the rebuilt mapper, so field "
                + field.name
                + " is no longer final");
      }
    }
  }

  private Optional<List<Step>> steps(ClassNode node, RebuildRule rule, Type[] arguments) {
    if (INCLUSION_RULE.equals(rule.builderName())) {
      var supported =
          arguments.length == 1
              && arguments[0].getInternalName().equals(INCLUDE)
              && (node.version & 0xFFFF) >= Opcodes.V1_8;
      return supported ? Optional.of(List.of(new Step(null, 0, null))) : Optional.empty();
    }
    var all = builderDescriptor(arguments);
    if (exists(rule.builderName(), all)) {
      return Optional.of(List.of(new Step(all, -1, null)));
    }
    var steps = new ArrayList<Step>();
    for (var i = 0; i < arguments.length; i++) {
      var single = builderDescriptor(arguments[i]);
      var wrapped = builderDescriptor(Type.getType("[" + arguments[i].getDescriptor()));
      if (exists(rule.builderName(), single)) {
        steps.add(new Step(single, i, null));
      } else if (arguments[i].getSort() == Type.OBJECT && exists(rule.builderName(), wrapped)) {
        steps.add(new Step(wrapped, i, arguments[i]));
      } else {
        return Optional.empty();
      }
    }
    return Optional.of(steps);
  }

  private boolean exists(String name, String descriptor) {
    return index.resolveMethod(BUILDER, name, descriptor).isFound();
  }

  private static String builderDescriptor(Type... arguments) {
    return Type.getMethodDescriptor(Type.getObjectType(BUILDER), arguments);
  }

  private void apply(ClassNode node, MethodNode method, Plan plan) {
    var call = plan.call();
    var helper = helper(node, plan);
    var after = new InsnList();
    if (!MAPPER.equals(call.owner)) {
      after.add(new TypeInsnNode(Opcodes.CHECKCAST, call.owner));
    }
    if (plan.target() instanceof Target.Local local) {
      after.add(new InsnNode(Opcodes.DUP));
      after.add(new VarInsnNode(Opcodes.ASTORE, local.slot()));
    } else if (plan.target() instanceof Target.ThisField field) {
      after.add(new InsnNode(Opcodes.DUP));
      after.add(new VarInsnNode(Opcodes.ALOAD, 0));
      after.add(new InsnNode(Opcodes.SWAP));
      var put =
          new FieldInsnNode(
              Opcodes.PUTFIELD, field.field().owner, field.field().name, field.field().desc);
      after.add(put);
      unfinal(node, method, put);
    } else if (plan.target() instanceof Target.StaticField field) {
      after.add(new InsnNode(Opcodes.DUP));
      var put =
          new FieldInsnNode(
              Opcodes.PUTSTATIC, field.field().owner, field.field().name, field.field().desc);
      after.add(put);
      unfinal(node, method, put);
    }
    method.instructions.insert(call, after);
    method.instructions.set(
        call, new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, helper.name, helper.desc, false));
    rewrites++;
  }

  private MethodNode helper(ClassNode node, Plan plan) {
    var arguments = Type.getArgumentTypes(plan.call().desc);
    var helperArguments = new Type[arguments.length + 1];
    helperArguments[0] = Type.getObjectType(MAPPER);
    System.arraycopy(arguments, 0, helperArguments, 1, arguments.length);
    var descriptor = Type.getMethodDescriptor(Type.getObjectType(MAPPER), helperArguments);
    var name = "jackson$" + plan.call().name;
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
    var slots = new int[arguments.length];
    var slot = 1;
    for (var i = 0; i < arguments.length; i++) {
      slots[i] = slot;
      slot += arguments[i].getSize();
    }
    helper.visitVarInsn(Opcodes.ALOAD, 0);
    helper.visitMethodInsn(Opcodes.INVOKEVIRTUAL, MAPPER, "rebuild", "()L" + BUILDER + ";", false);
    for (var step : plan.steps()) {
      if (step.descriptor() == null) {
        inclusion(node, helper, slots[0]);
        continue;
      }
      if (step.argument() < 0) {
        for (var i = 0; i < arguments.length; i++) {
          helper.visitVarInsn(arguments[i].getOpcode(Opcodes.ILOAD), slots[i]);
        }
      } else if (step.wrap() != null) {
        helper.visitInsn(Opcodes.ICONST_1);
        helper.visitTypeInsn(Opcodes.ANEWARRAY, step.wrap().getInternalName());
        helper.visitInsn(Opcodes.DUP);
        helper.visitInsn(Opcodes.ICONST_0);
        helper.visitVarInsn(Opcodes.ALOAD, slots[step.argument()]);
        helper.visitInsn(Opcodes.AASTORE);
      } else {
        var argument = arguments[step.argument()];
        helper.visitVarInsn(argument.getOpcode(Opcodes.ILOAD), slots[step.argument()]);
      }
      helper.visitMethodInsn(
          Opcodes.INVOKEVIRTUAL, BUILDER, plan.rule().builderName(), step.descriptor(), false);
    }
    helper.visitMethodInsn(Opcodes.INVOKEVIRTUAL, BUILDER, "build", "()L" + MAPPER + ";", false);
    helper.visitInsn(Opcodes.ARETURN);
    node.methods.add(helper);
    return helper;
  }

  /// `changeDefaultPropertyInclusion(ignored -> JsonInclude.Value.construct(include, include))`,
  /// which is what Jackson 2's `setSerializationInclusion(include)` set.
  private static void inclusion(ClassNode node, MethodNode helper, int slot) {
    var value = "L" + INCLUSION + ";";
    var constant = "jackson$constantInclusion";
    var constantDescriptor = "(" + value + value + ")" + value;
    if (node.methods.stream().noneMatch(m -> m.name.equals(constant))) {
      var method =
          new MethodNode(
              Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
              constant,
              constantDescriptor,
              null,
              null);
      method.visitVarInsn(Opcodes.ALOAD, 0);
      method.visitInsn(Opcodes.ARETURN);
      node.methods.add(method);
    }
    helper.visitVarInsn(Opcodes.ALOAD, slot);
    helper.visitVarInsn(Opcodes.ALOAD, slot);
    helper.visitMethodInsn(
        Opcodes.INVOKESTATIC,
        INCLUSION,
        "construct",
        "(L" + INCLUDE + ";L" + INCLUDE + ";)" + value,
        false);
    helper.visitInvokeDynamicInsn(
        "apply",
        "(" + value + ")Ljava/util/function/UnaryOperator;",
        new Handle(
            Opcodes.H_INVOKESTATIC,
            "java/lang/invoke/LambdaMetafactory",
            "metafactory",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;"
                + "Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;"
                + "Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;",
            false),
        Type.getType("(Ljava/lang/Object;)Ljava/lang/Object;"),
        new Handle(Opcodes.H_INVOKESTATIC, node.name, constant, constantDescriptor, false),
        Type.getType("(" + value + ")" + value));
    helper.visitMethodInsn(
        Opcodes.INVOKEVIRTUAL,
        BUILDER,
        INCLUSION_RULE,
        "(Ljava/util/function/UnaryOperator;)L" + BUILDER + ";",
        false);
  }

  private static String where(ClassNode node, MethodNode method) {
    return node.name.replace('/', '.') + "." + method.name;
  }
}
