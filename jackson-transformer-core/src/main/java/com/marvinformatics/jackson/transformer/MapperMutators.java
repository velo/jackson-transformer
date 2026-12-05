package com.marvinformatics.jackson.transformer;

import com.marvinformatics.jackson.transformer.MappingRules.RebuildRule;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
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

  private static final String JACKSON3_MAPPER = "tools/jackson/databind/ObjectMapper";
  private static final String JACKSON3_MAPPER_BUILDER = "tools/jackson/databind/cfg/MapperBuilder";
  private static final String JSON_INCLUDE_ENUM =
      "com/fasterxml/jackson/annotation/JsonInclude$Include";
  private static final String JSON_INCLUDE_VALUE =
      "com/fasterxml/jackson/annotation/JsonInclude$Value";
  private static final String CHANGE_DEFAULT_PROPERTY_INCLUSION = "changeDefaultPropertyInclusion";
  private static final String LAMBDA_METAFACTORY_DESCRIPTOR =
      """
      (Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;\
      Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;\
      Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/CallSite;\
      """;

  private final ClassIndex classIndex;
  private final List<RebuildRule> rebuildRules;
  private final List<String> transformWarnings;
  private int rewrittenCallCount;

  MapperMutators(
      ClassIndex classIndex, List<RebuildRule> rebuildRules, List<String> transformWarnings) {
    this.classIndex = classIndex;
    this.rebuildRules = rebuildRules;
    this.transformWarnings = transformWarnings;
  }

  int getRewrittenCallCount() {
    return rewrittenCallCount;
  }

  /// Where the rewritten call stores the new mapper.
  private sealed interface MapperStoreTarget {
    InsnList store();

    record Local(int slot) implements MapperStoreTarget {
      @Override
      public InsnList store() {
        var store = new InsnList();
        store.add(new InsnNode(Opcodes.DUP));
        store.add(new VarInsnNode(Opcodes.ASTORE, slot));
        return store;
      }
    }

    record Field(FieldInsnNode read) implements MapperStoreTarget {
      @Override
      public InsnList store() {
        var instance = read.getOpcode() == Opcodes.GETFIELD;
        var store = new InsnList();
        store.add(new InsnNode(Opcodes.DUP));
        if (instance) {
          store.add(new VarInsnNode(Opcodes.ALOAD, 0));
          store.add(new InsnNode(Opcodes.SWAP));
        }
        store.add(
            new FieldInsnNode(
                instance ? Opcodes.PUTFIELD : Opcodes.PUTSTATIC, read.owner, read.name, read.desc));
        return store;
      }
    }

    /// The receiver was a fresh mapper or a copy: the caller uses the call's result directly.
    record Discarded() implements MapperStoreTarget {
      @Override
      public InsnList store() {
        return new InsnList();
      }
    }
  }

  /// One builder call inside the rebuild helper.
  private sealed interface BuilderCall {
    void emit(MethodNode rebuildMethod, RebuildRule rule, Type[] argumentTypes, int[] slots);

    record AllArguments(String descriptor) implements BuilderCall {
      @Override
      public void emit(
          MethodNode rebuildMethod, RebuildRule rule, Type[] argumentTypes, int[] slots) {
        for (var i = 0; i < argumentTypes.length; i++) {
          rebuildMethod.visitVarInsn(argumentTypes[i].getOpcode(Opcodes.ILOAD), slots[i]);
        }
        invokeBuilder(rebuildMethod, rule.builderMethodName(), descriptor);
      }
    }

    record SingleArgument(String descriptor, int argumentIndex) implements BuilderCall {
      @Override
      public void emit(
          MethodNode rebuildMethod, RebuildRule rule, Type[] argumentTypes, int[] slots) {
        rebuildMethod.visitVarInsn(
            argumentTypes[argumentIndex].getOpcode(Opcodes.ILOAD), slots[argumentIndex]);
        invokeBuilder(rebuildMethod, rule.builderMethodName(), descriptor);
      }
    }

    record WrappedArgument(String descriptor, int argumentIndex, Type arrayElementType)
        implements BuilderCall {
      @Override
      public void emit(
          MethodNode rebuildMethod, RebuildRule rule, Type[] argumentTypes, int[] slots) {
        rebuildMethod.visitInsn(Opcodes.ICONST_1);
        rebuildMethod.visitTypeInsn(Opcodes.ANEWARRAY, arrayElementType.getInternalName());
        rebuildMethod.visitInsn(Opcodes.DUP);
        rebuildMethod.visitInsn(Opcodes.ICONST_0);
        rebuildMethod.visitVarInsn(Opcodes.ALOAD, slots[argumentIndex]);
        rebuildMethod.visitInsn(Opcodes.AASTORE);
        invokeBuilder(rebuildMethod, rule.builderMethodName(), descriptor);
      }
    }

    record Inclusion(ClassNode classNode) implements BuilderCall {
      @Override
      public void emit(
          MethodNode rebuildMethod, RebuildRule rule, Type[] argumentTypes, int[] slots) {
        emitSetSerializationInclusion(classNode, rebuildMethod, slots[0]);
      }
    }
  }

  private record MutatorRewritePlan(
      MethodInsnNode call,
      RebuildRule rule,
      MapperStoreTarget target,
      List<BuilderCall> rebuildSteps) {}

  void rewriteMutatorCallsToRebuild(ClassNode classNode, MethodNode method) {
    if (rebuildRules.isEmpty() || method.instructions == null || method.instructions.size() == 0) {
      return;
    }
    var candidates = new LinkedHashMap<MethodInsnNode, RebuildRule>();
    for (var insn : method.instructions) {
      if (insn instanceof MethodInsnNode call
          && call.getOpcode() == Opcodes.INVOKEVIRTUAL
          && isDefinitelyUndeclared(call)) {
        findRebuildRule(call).ifPresent(rule -> candidates.put(call, rule));
      }
    }
    if (candidates.isEmpty()) {
      return;
    }
    Frame<SourceValue>[] frames;
    try {
      frames = new Analyzer<>(new SourceInterpreter()).analyze(classNode.name, method);
    } catch (AnalyzerException e) {
      transformWarnings.add(
          formatQualifiedMethodName(classNode, method)
              + " could not be analysed for mapper mutators: "
              + e);
      return;
    }
    var plans = new ArrayList<MutatorRewritePlan>();
    var plannedTargets = new HashMap<AbstractInsnNode, MapperStoreTarget>();
    candidates.forEach(
        (call, rule) -> {
          var argumentTypes = Type.getArgumentTypes(call.desc);
          var rebuildSteps = findBuilderSteps(classNode, rule, argumentTypes);
          if (rebuildSteps.isEmpty()) {
            transformWarnings.add(
                formatQualifiedMethodName(classNode, method)
                    + " calls "
                    + call.name
                    + " with arguments no Jackson 3 builder method takes");
            return;
          }
          var frame = frames[method.instructions.indexOf(call)];
          var receiver = frame.getStack(frame.getStackSize() - argumentTypes.length - 1);
          var reassignmentTarget =
              findReassignmentTarget(classNode, method, frames, receiver, plannedTargets, call);
          if (reassignmentTarget.isEmpty()) {
            transformWarnings.add(
                formatQualifiedMethodName(classNode, method)
                    + " calls "
                    + call.name
                    + " on a mapper it cannot reassign; Jackson 3 mappers are immutable");
            return;
          }
          if (reassignmentTarget.get() instanceof MapperStoreTarget.Local local
              && copiesLocal(method, local.slot())) {
            transformWarnings.add(
                formatQualifiedMethodName(classNode, method)
                    + " calls "
                    + call.name
                    + " on a mapper another local variable also holds; that copy keeps its"
                    + " configuration");
          }
          plannedTargets.put(call, reassignmentTarget.get());
          plans.add(
              new MutatorRewritePlan(call, rule, reassignmentTarget.get(), rebuildSteps.get()));
        });
    plans.forEach(plan -> rewriteCallToRebuildHelper(classNode, method, plan));
  }

  private boolean isDefinitelyUndeclared(MethodInsnNode call) {
    var lookup = classIndex.resolveMethod(call.owner, call.name, call.desc);
    return !lookup.isFound() && !lookup.isUnknown();
  }

  private Optional<RebuildRule> findRebuildRule(MethodInsnNode call) {
    return rebuildRules.stream()
        .filter(
            r ->
                r.mutatorName().equals(call.name) && classIndex.isAssignable(call.owner, r.owner()))
        .findFirst();
  }

  private Optional<MapperStoreTarget> findReassignmentTarget(
      ClassNode classNode,
      MethodNode method,
      Frame<SourceValue>[] frames,
      SourceValue receiver,
      Map<AbstractInsnNode, MapperStoreTarget> plannedTargets,
      MethodInsnNode call) {
    if (receiver.insns.size() != 1) {
      return Optional.empty();
    }
    var receiverSource = receiver.insns.iterator().next();
    if (receiverSource.getOpcode() == Opcodes.DUP) {
      var dupFrame = frames[method.instructions.indexOf(receiverSource)];
      var duplicated = dupFrame.getStack(dupFrame.getStackSize() - 1);
      if (duplicated.insns.size() == 1
          && duplicated.insns.iterator().next().getOpcode() == Opcodes.NEW) {
        return Optional.of(new MapperStoreTarget.Discarded());
      }
    }
    var isStatic = (method.access & Opcodes.ACC_STATIC) != 0;
    if (receiverSource instanceof VarInsnNode load && load.getOpcode() == Opcodes.ALOAD) {
      var parameterSlots = isStatic ? 0 : 1;
      for (var argument : Type.getArgumentTypes(method.desc)) {
        parameterSlots += argument.getSize();
      }
      return load.var < parameterSlots
          ? Optional.empty()
          : Optional.of(new MapperStoreTarget.Local(load.var));
    }
    if (receiverSource instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD) {
      var getFieldFrame = frames[method.instructions.indexOf(field)];
      var fieldOwnerValue = getFieldFrame.getStack(getFieldFrame.getStackSize() - 1);
      var loadsThis =
          !isStatic
              && fieldOwnerValue.insns.size() == 1
              && fieldOwnerValue.insns.iterator().next() instanceof VarInsnNode load
              && load.getOpcode() == Opcodes.ALOAD
              && load.var == 0;
      return loadsThis && canReassignField(classNode, field)
          ? Optional.of(new MapperStoreTarget.Field(field))
          : Optional.empty();
    }
    if (receiverSource instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETSTATIC) {
      return canReassignField(classNode, field)
          ? Optional.of(new MapperStoreTarget.Field(field))
          : Optional.empty();
    }
    if (plannedTargets.containsKey(receiverSource)) {
      return Optional.of(plannedTargets.get(receiverSource));
    }
    if (receiverSource instanceof MethodInsnNode refused
        && isDefinitelyUndeclared(refused)
        && findRebuildRule(refused).isPresent()) {
      return Optional.empty();
    }
    var nextRealInstruction = call.getNext();
    while (nextRealInstruction != null && nextRealInstruction.getOpcode() < 0) {
      nextRealInstruction = nextRealInstruction.getNext();
    }
    if (receiverSource instanceof MethodInsnNode
        && nextRealInstruction != null
        && nextRealInstruction.getOpcode() != Opcodes.POP) {
      transformWarnings.add(
          formatQualifiedMethodName(classNode, method)
              + " calls "
              + call.name
              + " on a mapper returned by a method; the rewrite configures a copy, the original"
              + " instance keeps its configuration");
      return Optional.of(new MapperStoreTarget.Discarded());
    }
    return Optional.empty();
  }

  /// Whether the method copies the mapper in `slot` to or from another local, as `var b = a`
  /// and Kotlin's `apply` do.
  private static boolean copiesLocal(MethodNode method, int slot) {
    for (var insn : method.instructions) {
      if (insn instanceof VarInsnNode load
          && load.getOpcode() == Opcodes.ALOAD
          && load.getNext() instanceof VarInsnNode store
          && store.getOpcode() == Opcodes.ASTORE
          && load.var != store.var
          && (load.var == slot || store.var == slot)) {
        return true;
      }
    }
    return false;
  }

  /// An interface field is always `final`, and only its initializer may assign it.
  private boolean canReassignField(ClassNode classNode, FieldInsnNode field) {
    var lookup = classIndex.resolveField(field.owner, field.name, field.desc);
    if (!lookup.isFound()) {
      return false;
    }
    var member = lookup.value();
    return !member.isFinal()
        || (member.owner().equals(classNode.name) && !SyntheticHelpers.isInterface(classNode));
  }

  /// A `final` field of this class assigned outside its initializer loses `final`, the only way
  /// the JVM lets the rebuilt mapper be stored there.
  private void removeFinalFromReassignedField(
      ClassNode classNode, MethodNode method, FieldInsnNode fieldRead) {
    var initializerName = fieldRead.getOpcode() == Opcodes.GETSTATIC ? "<clinit>" : "<init>";
    if (!fieldRead.owner.equals(classNode.name) || method.name.equals(initializerName)) {
      return;
    }
    for (var declaredField : classNode.fields) {
      if (declaredField.name.equals(fieldRead.name)
          && declaredField.desc.equals(fieldRead.desc)
          && (declaredField.access & Opcodes.ACC_FINAL) != 0) {
        declaredField.access &= ~Opcodes.ACC_FINAL;
        transformWarnings.add(
            formatQualifiedMethodName(classNode, method)
                + " reassigns the rebuilt mapper, so field "
                + fieldRead.name
                + " is no longer final");
      }
    }
  }

  private Optional<List<BuilderCall>> findBuilderSteps(
      ClassNode classNode, RebuildRule rule, Type[] argumentTypes) {
    if (CHANGE_DEFAULT_PROPERTY_INCLUSION.equals(rule.builderMethodName())) {
      var supported =
          argumentTypes.length == 1 && JSON_INCLUDE_ENUM.equals(argumentTypes[0].getInternalName());
      return supported
          ? Optional.of(List.of(new BuilderCall.Inclusion(classNode)))
          : Optional.empty();
    }
    var allArgumentsDescriptor = buildBuilderMethodDescriptor(argumentTypes);
    if (builderHasMethod(rule.builderMethodName(), allArgumentsDescriptor)) {
      return Optional.of(List.of(new BuilderCall.AllArguments(allArgumentsDescriptor)));
    }
    var steps = new ArrayList<BuilderCall>();
    for (var i = 0; i < argumentTypes.length; i++) {
      var singleArgumentDescriptor = buildBuilderMethodDescriptor(argumentTypes[i]);
      var arrayArgumentDescriptor =
          buildBuilderMethodDescriptor(Type.getType("[" + argumentTypes[i].getDescriptor()));
      if (builderHasMethod(rule.builderMethodName(), singleArgumentDescriptor)) {
        steps.add(new BuilderCall.SingleArgument(singleArgumentDescriptor, i));
      } else if (argumentTypes[i].getSort() == Type.OBJECT
          && builderHasMethod(rule.builderMethodName(), arrayArgumentDescriptor)) {
        steps.add(new BuilderCall.WrappedArgument(arrayArgumentDescriptor, i, argumentTypes[i]));
      } else {
        return Optional.empty();
      }
    }
    return Optional.of(steps);
  }

  private boolean builderHasMethod(String methodName, String methodDescriptor) {
    return classIndex
        .resolveMethod(JACKSON3_MAPPER_BUILDER, methodName, methodDescriptor)
        .isFound();
  }

  private static String buildBuilderMethodDescriptor(Type... parameterTypes) {
    return Type.getMethodDescriptor(Type.getObjectType(JACKSON3_MAPPER_BUILDER), parameterTypes);
  }

  private static void invokeBuilder(MethodNode rebuildMethod, String name, String descriptor) {
    rebuildMethod.visitMethodInsn(
        Opcodes.INVOKEVIRTUAL, JACKSON3_MAPPER_BUILDER, name, descriptor, false);
  }

  private void rewriteCallToRebuildHelper(
      ClassNode classNode, MethodNode method, MutatorRewritePlan plan) {
    var call = plan.call();
    var rebuildMethod = findOrAddRebuildMethod(classNode, plan);
    var after = new InsnList();
    if (!JACKSON3_MAPPER.equals(call.owner)) {
      after.add(new TypeInsnNode(Opcodes.CHECKCAST, call.owner));
    }
    after.add(plan.target().store());
    if (plan.target() instanceof MapperStoreTarget.Field field) {
      removeFinalFromReassignedField(classNode, method, field.read());
    }
    method.instructions.insert(call, after);
    method.instructions.set(call, SyntheticHelpers.invoke(classNode, rebuildMethod));
    rewrittenCallCount++;
  }

  private static MethodNode findOrAddRebuildMethod(ClassNode classNode, MutatorRewritePlan plan) {
    var argumentTypes = Type.getArgumentTypes(plan.call().desc);
    var rebuildArguments =
        SyntheticHelpers.withReceiver(Type.getObjectType(JACKSON3_MAPPER), argumentTypes);
    var descriptor =
        Type.getMethodDescriptor(Type.getObjectType(JACKSON3_MAPPER), rebuildArguments);
    var name = "jackson$" + plan.call().name;
    return SyntheticHelpers.getOrAdd(
        classNode,
        name,
        descriptor,
        () -> {
          var rebuildMethod = SyntheticHelpers.privateStatic(name, descriptor);
          var slots = SyntheticHelpers.slots(argumentTypes, 1);
          rebuildMethod.visitVarInsn(Opcodes.ALOAD, 0);
          rebuildMethod.visitMethodInsn(
              Opcodes.INVOKEVIRTUAL,
              JACKSON3_MAPPER,
              "rebuild",
              "()L" + JACKSON3_MAPPER_BUILDER + ";",
              false);
          plan.rebuildSteps()
              .forEach(step -> step.emit(rebuildMethod, plan.rule(), argumentTypes, slots));
          invokeBuilder(rebuildMethod, "build", "()L" + JACKSON3_MAPPER + ";");
          rebuildMethod.visitInsn(Opcodes.ARETURN);
          return rebuildMethod;
        });
  }

  /// `changeDefaultPropertyInclusion(ignored -> JsonInclude.Value.construct(include, include))`,
  /// which is what Jackson 2's `setSerializationInclusion(include)` set.
  private static void emitSetSerializationInclusion(
      ClassNode classNode, MethodNode rebuildMethod, int includeArgumentSlot) {
    var inclusionDescriptor = "L" + JSON_INCLUDE_VALUE + ";";
    var constantMethodName = "jackson$constantInclusion";
    var constantDescriptor =
        "(" + inclusionDescriptor + inclusionDescriptor + ")" + inclusionDescriptor;
    SyntheticHelpers.getOrAdd(
        classNode,
        constantMethodName,
        constantDescriptor,
        () -> {
          var constantMethod =
              SyntheticHelpers.privateStatic(constantMethodName, constantDescriptor);
          constantMethod.visitVarInsn(Opcodes.ALOAD, 0);
          constantMethod.visitInsn(Opcodes.ARETURN);
          return constantMethod;
        });
    rebuildMethod.visitVarInsn(Opcodes.ALOAD, includeArgumentSlot);
    rebuildMethod.visitVarInsn(Opcodes.ALOAD, includeArgumentSlot);
    rebuildMethod.visitMethodInsn(
        Opcodes.INVOKESTATIC,
        JSON_INCLUDE_VALUE,
        "construct",
        "(L" + JSON_INCLUDE_ENUM + ";L" + JSON_INCLUDE_ENUM + ";)" + inclusionDescriptor,
        false);
    rebuildMethod.visitInvokeDynamicInsn(
        "apply",
        "(" + inclusionDescriptor + ")Ljava/util/function/UnaryOperator;",
        new Handle(
            Opcodes.H_INVOKESTATIC,
            "java/lang/invoke/LambdaMetafactory",
            "metafactory",
            LAMBDA_METAFACTORY_DESCRIPTOR,
            false),
        Type.getType("(Ljava/lang/Object;)Ljava/lang/Object;"),
        new Handle(
            Opcodes.H_INVOKESTATIC,
            classNode.name,
            constantMethodName,
            constantDescriptor,
            SyntheticHelpers.isInterface(classNode)),
        Type.getType("(" + inclusionDescriptor + ")" + inclusionDescriptor));
    invokeBuilder(
        rebuildMethod,
        CHANGE_DEFAULT_PROPERTY_INCLUSION,
        "(Ljava/util/function/UnaryOperator;)L" + JACKSON3_MAPPER_BUILDER + ";");
  }

  private static String formatQualifiedMethodName(ClassNode classNode, MethodNode method) {
    return classNode.name.replace('/', '.') + "." + method.name;
  }
}
