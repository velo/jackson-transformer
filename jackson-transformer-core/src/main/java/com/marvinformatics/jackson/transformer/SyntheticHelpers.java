package com.marvinformatics.jackson.transformer;

import java.util.function.Supplier;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/// The `private static synthetic jackson$…` methods a rewrite adds to the class it rewrites.
final class SyntheticHelpers {

  private SyntheticHelpers() {}

  static MethodNode getOrAdd(
      ClassNode classNode, String name, String descriptor, Supplier<MethodNode> body) {
    for (var existing : classNode.methods) {
      if (existing.name.equals(name) && existing.desc.equals(descriptor)) {
        return existing;
      }
    }
    var helper = body.get();
    classNode.methods.add(helper);
    return helper;
  }

  static MethodNode privateStatic(String name, String descriptor) {
    return new MethodNode(
        Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
        name,
        descriptor,
        null,
        null);
  }

  static MethodInsnNode invoke(ClassNode classNode, MethodNode helper) {
    return new MethodInsnNode(
        Opcodes.INVOKESTATIC, classNode.name, helper.name, helper.desc, isInterface(classNode));
  }

  static boolean isInterface(ClassNode classNode) {
    return (classNode.access & Opcodes.ACC_INTERFACE) != 0;
  }

  static Type[] withReceiver(Type receiver, Type[] argumentTypes) {
    var helperArgumentTypes = new Type[argumentTypes.length + 1];
    helperArgumentTypes[0] = receiver;
    System.arraycopy(argumentTypes, 0, helperArgumentTypes, 1, argumentTypes.length);
    return helperArgumentTypes;
  }

  /// The local variable slot of each argument, the first one at `firstSlot`.
  static int[] slots(Type[] argumentTypes, int firstSlot) {
    var argumentSlots = new int[argumentTypes.length];
    var nextFreeSlot = firstSlot;
    for (var i = 0; i < argumentTypes.length; i++) {
      argumentSlots[i] = nextFreeSlot;
      nextFreeSlot += argumentTypes[i].getSize();
    }
    return argumentSlots;
  }
}
