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
final class UrlReadBridgeGenerator {

  private UrlReadBridgeGenerator() {}

  static MethodNode getOrAddUrlReadHelper(
      ClassNode classNode, MethodInsnNode urlOverloadCall, String streamDescriptor) {
    var helperArgumentTypes =
        SyntheticHelpers.withReceiver(
            Type.getObjectType(urlOverloadCall.owner), Type.getArgumentTypes(urlOverloadCall.desc));
    var helperDescriptor =
        Type.getMethodDescriptor(Type.getReturnType(urlOverloadCall.desc), helperArgumentTypes);
    var helperName = "jackson$" + urlOverloadCall.name;
    return SyntheticHelpers.getOrAdd(
        classNode,
        helperName,
        helperDescriptor,
        () ->
            generateHelperMethod(
                urlOverloadCall,
                streamDescriptor,
                helperDescriptor,
                helperName,
                helperArgumentTypes));
  }

  /// Frames are computed by a throwaway class so the target class keeps `COMPUTE_MAXS`.
  private static MethodNode generateHelperMethod(
      MethodInsnNode urlOverloadCall,
      String streamDescriptor,
      String helperDescriptor,
      String helperName,
      Type[] helperArgumentTypes) {
    var throwawayClassWriter =
        new ClassWriter(ClassWriter.COMPUTE_FRAMES) {
          @Override
          protected String getCommonSuperClass(String type1, String type2) {
            return "java/lang/Object";
          }
        };
    throwawayClassWriter.visit(
        Opcodes.V17, Opcodes.ACC_PUBLIC, "jackson$Helper", null, "java/lang/Object", null);
    var helperMethodVisitor =
        throwawayClassWriter.visitMethod(
            Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
            helperName,
            helperDescriptor,
            null,
            null);
    helperMethodVisitor.visitCode();
    var argumentSlots = SyntheticHelpers.slots(helperArgumentTypes, 0);
    var streamSlot =
        argumentSlots[argumentSlots.length - 1]
            + helperArgumentTypes[helperArgumentTypes.length - 1].getSize();
    var resultSlot = streamSlot + 1;
    var returnType = Type.getReturnType(helperDescriptor);
    var streamOverloadClosesStream = !"readValues".equals(urlOverloadCall.name);
    helperMethodVisitor.visitVarInsn(Opcodes.ALOAD, argumentSlots[1]);
    helperMethodVisitor.visitMethodInsn(
        Opcodes.INVOKEVIRTUAL, "java/net/URL", "openStream", "()Ljava/io/InputStream;", false);
    helperMethodVisitor.visitVarInsn(Opcodes.ASTORE, streamSlot);
    var streamTryStart = new Label();
    var streamTryEnd = new Label();
    var streamFailureHandler = new Label();
    helperMethodVisitor.visitTryCatchBlock(
        streamTryStart, streamTryEnd, streamFailureHandler, null);
    helperMethodVisitor.visitLabel(streamTryStart);
    helperMethodVisitor.visitVarInsn(Opcodes.ALOAD, argumentSlots[0]);
    helperMethodVisitor.visitVarInsn(Opcodes.ALOAD, streamSlot);
    for (var i = 2; i < helperArgumentTypes.length; i++) {
      helperMethodVisitor.visitVarInsn(
          helperArgumentTypes[i].getOpcode(Opcodes.ILOAD), argumentSlots[i]);
    }
    helperMethodVisitor.visitMethodInsn(
        urlOverloadCall.getOpcode(),
        urlOverloadCall.owner,
        urlOverloadCall.name,
        streamDescriptor,
        urlOverloadCall.getOpcode() == Opcodes.INVOKEINTERFACE);
    helperMethodVisitor.visitLabel(streamTryEnd);
    if (streamOverloadClosesStream) {
      helperMethodVisitor.visitVarInsn(returnType.getOpcode(Opcodes.ISTORE), resultSlot);
      helperMethodVisitor.visitVarInsn(Opcodes.ALOAD, streamSlot);
      helperMethodVisitor.visitMethodInsn(
          Opcodes.INVOKEVIRTUAL, "java/io/InputStream", "close", "()V", false);
      helperMethodVisitor.visitVarInsn(returnType.getOpcode(Opcodes.ILOAD), resultSlot);
    }
    helperMethodVisitor.visitInsn(returnType.getOpcode(Opcodes.IRETURN));
    helperMethodVisitor.visitLabel(streamFailureHandler);
    emitCloseAndRethrowHandler(helperMethodVisitor, streamSlot, resultSlot);
    helperMethodVisitor.visitMaxs(0, 0);
    helperMethodVisitor.visitEnd();
    return finishAndExtractMethod(throwawayClassWriter, helperName);
  }

  /// `catch (Throwable t) { try { stream.close(); } catch (Throwable s) { t.addSuppressed(s); }
  /// throw t; }`
  private static void emitCloseAndRethrowHandler(
      MethodVisitor helperMethodVisitor, int streamSlot, int thrownSlot) {
    helperMethodVisitor.visitVarInsn(Opcodes.ASTORE, thrownSlot);
    var closeStart = new Label();
    var closeEnd = new Label();
    var closeFailedHandler = new Label();
    var rethrow = new Label();
    helperMethodVisitor.visitTryCatchBlock(
        closeStart, closeEnd, closeFailedHandler, "java/lang/Throwable");
    helperMethodVisitor.visitLabel(closeStart);
    helperMethodVisitor.visitVarInsn(Opcodes.ALOAD, streamSlot);
    helperMethodVisitor.visitMethodInsn(
        Opcodes.INVOKEVIRTUAL, "java/io/InputStream", "close", "()V", false);
    helperMethodVisitor.visitLabel(closeEnd);
    helperMethodVisitor.visitJumpInsn(Opcodes.GOTO, rethrow);
    helperMethodVisitor.visitLabel(closeFailedHandler);
    var suppressedSlot = thrownSlot + 1;
    helperMethodVisitor.visitVarInsn(Opcodes.ASTORE, suppressedSlot);
    helperMethodVisitor.visitVarInsn(Opcodes.ALOAD, thrownSlot);
    helperMethodVisitor.visitVarInsn(Opcodes.ALOAD, suppressedSlot);
    helperMethodVisitor.visitMethodInsn(
        Opcodes.INVOKEVIRTUAL,
        "java/lang/Throwable",
        "addSuppressed",
        "(Ljava/lang/Throwable;)V",
        false);
    helperMethodVisitor.visitLabel(rethrow);
    helperMethodVisitor.visitVarInsn(Opcodes.ALOAD, thrownSlot);
    helperMethodVisitor.visitInsn(Opcodes.ATHROW);
  }

  private static MethodNode finishAndExtractMethod(ClassWriter classWriter, String methodName) {
    classWriter.visitEnd();
    var holder = new ClassNode();
    new ClassReader(classWriter.toByteArray()).accept(holder, 0);
    return holder.methods.stream().filter(m -> m.name.equals(methodName)).findFirst().orElseThrow();
  }
}
