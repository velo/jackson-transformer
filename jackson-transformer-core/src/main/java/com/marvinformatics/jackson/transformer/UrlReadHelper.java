package com.marvinformatics.jackson.transformer;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/// Builds `static R jackson$readTree(Owner owner, URL url, ...)`, which calls the `InputStream`
/// overload with `url.openStream()` and closes the stream like try-with-resources.
final class UrlReadHelper {

  private UrlReadHelper() {}

  static MethodNode create(
      ClassNode node, MethodInsnNode call, String streamDescriptor, boolean closes) {
    var arguments = Type.getArgumentTypes(call.desc);
    var helperArguments = new Type[arguments.length + 1];
    helperArguments[0] = Type.getObjectType(call.owner);
    System.arraycopy(arguments, 0, helperArguments, 1, arguments.length);
    var returnType = Type.getReturnType(call.desc);
    var descriptor = Type.getMethodDescriptor(returnType, helperArguments);
    var name = "jackson$" + call.name;
    for (var existing : node.methods) {
      if (existing.name.equals(name) && existing.desc.equals(descriptor)) {
        return existing;
      }
    }
    var helper = compile(call, streamDescriptor, descriptor, name, helperArguments, closes);
    node.methods.add(helper);
    return helper;
  }

  /// Frames are computed by a throwaway class so the target class keeps `COMPUTE_MAXS`.
  private static MethodNode compile(
      MethodInsnNode call,
      String streamDescriptor,
      String descriptor,
      String name,
      Type[] arguments,
      boolean closes) {
    var writer =
        new ClassWriter(ClassWriter.COMPUTE_FRAMES) {
          @Override
          protected String getCommonSuperClass(String type1, String type2) {
            return "java/lang/Object";
          }
        };
    writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "jackson$Helper", null, "java/lang/Object", null);
    var method =
        writer.visitMethod(
            Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
            name,
            descriptor,
            null,
            null);
    method.visitCode();
    var slot = 0;
    var slots = new int[arguments.length];
    for (var i = 0; i < arguments.length; i++) {
      slots[i] = slot;
      slot += arguments[i].getSize();
    }
    var stream = slot;
    var result = slot + 1;
    var returnType = Type.getReturnType(descriptor);
    var itf = call.getOpcode() == Opcodes.INVOKEINTERFACE;
    method.visitVarInsn(Opcodes.ALOAD, slots[1]);
    method.visitMethodInsn(
        Opcodes.INVOKEVIRTUAL, "java/net/URL", "openStream", "()Ljava/io/InputStream;", false);
    method.visitVarInsn(Opcodes.ASTORE, stream);
    var start = new Label();
    var end = new Label();
    var handler = new Label();
    method.visitTryCatchBlock(start, end, handler, null);
    method.visitLabel(start);
    method.visitVarInsn(Opcodes.ALOAD, slots[0]);
    method.visitVarInsn(Opcodes.ALOAD, stream);
    for (var i = 2; i < arguments.length; i++) {
      method.visitVarInsn(arguments[i].getOpcode(Opcodes.ILOAD), slots[i]);
    }
    method.visitMethodInsn(call.getOpcode(), call.owner, call.name, streamDescriptor, itf);
    method.visitLabel(end);
    if (!closes) {
      method.visitInsn(returnType.getOpcode(Opcodes.IRETURN));
      method.visitLabel(handler);
      closeAndRethrow(method, stream, stream + 1);
      method.visitMaxs(0, 0);
      method.visitEnd();
      return read(writer, name);
    }
    method.visitVarInsn(returnType.getOpcode(Opcodes.ISTORE), result);
    method.visitVarInsn(Opcodes.ALOAD, stream);
    method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/io/InputStream", "close", "()V", false);
    method.visitVarInsn(returnType.getOpcode(Opcodes.ILOAD), result);
    method.visitInsn(returnType.getOpcode(Opcodes.IRETURN));
    method.visitLabel(handler);
    closeAndRethrow(method, stream, result);
    method.visitMaxs(0, 0);
    method.visitEnd();
    return read(writer, name);
  }

  /// `catch (Throwable t) { try { stream.close(); } catch (Throwable s) { t.addSuppressed(s); }
  /// throw t; }`
  private static void closeAndRethrow(MethodVisitor method, int stream, int thrown) {
    method.visitVarInsn(Opcodes.ASTORE, thrown);
    var closeStart = new Label();
    var closeEnd = new Label();
    var suppressed = new Label();
    var rethrow = new Label();
    method.visitTryCatchBlock(closeStart, closeEnd, suppressed, "java/lang/Throwable");
    method.visitLabel(closeStart);
    method.visitVarInsn(Opcodes.ALOAD, stream);
    method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/io/InputStream", "close", "()V", false);
    method.visitLabel(closeEnd);
    method.visitJumpInsn(Opcodes.GOTO, rethrow);
    method.visitLabel(suppressed);
    method.visitVarInsn(Opcodes.ASTORE, thrown + 1);
    method.visitVarInsn(Opcodes.ALOAD, thrown);
    method.visitVarInsn(Opcodes.ALOAD, thrown + 1);
    method.visitMethodInsn(
        Opcodes.INVOKEVIRTUAL,
        "java/lang/Throwable",
        "addSuppressed",
        "(Ljava/lang/Throwable;)V",
        false);
    method.visitLabel(rethrow);
    method.visitVarInsn(Opcodes.ALOAD, thrown);
    method.visitInsn(Opcodes.ATHROW);
  }

  private static MethodNode read(ClassWriter writer, String name) {
    writer.visitEnd();
    var holder = new ClassNode();
    new ClassReader(writer.toByteArray()).accept(holder, 0);
    return holder.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
  }
}
