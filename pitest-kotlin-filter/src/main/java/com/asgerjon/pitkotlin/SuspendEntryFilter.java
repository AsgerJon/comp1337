package com.asgerjon.pitkotlin;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.pitest.bytecode.analysis.ClassTree;
import org.pitest.bytecode.analysis.MethodTree;
import org.pitest.mutationtest.build.InterceptorType;
import org.pitest.mutationtest.build.MutationInterceptor;
import org.pitest.mutationtest.engine.Mutater;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Drops one provably equivalent mutant per Kotlin suspend function.
 *
 * <p>A suspend function compiles to a state machine whose label-0 branch
 * starts with {@code ResultKt.throwOnFailure(result)}. On first entry the
 * result slot is always empty, so removing that call can never change
 * behaviour. Calls at later labels run on resumption and can rethrow a
 * real failure; those are left alone and must be killed by tests.
 */
public final class SuspendEntryFilter implements MutationInterceptor {
  private static final String VOID_CALL =
    "org.pitest.mutationtest.engine.gregor.mutators.VoidMethodCallMutator";
  private static final String CONTINUATION =
    "Lkotlin/coroutines/Continuation;)";

  private ClassTree tree;

  @Override
  public InterceptorType type() {
    return InterceptorType.FILTER;
  }

  @Override
  public void begin(ClassTree clazz) {
    tree = clazz;
  }

  @Override
  public Collection<MutationDetails> intercept(
      Collection<MutationDetails> mutations, Mutater mutater) {
    return mutations.stream()
      .filter(m -> !isEntryCheck(m))
      .collect(Collectors.toList());
  }

  @Override
  public void end() {
    tree = null;
  }

  private boolean isEntryCheck(MutationDetails mutation) {
    if (!VOID_CALL.equals(mutation.getMutator())) {
      return false;
    }
    Optional<MethodTree> method =
      tree.method(mutation.getId().getLocation());
    if (!method.isPresent()) {
      return false;
    }
    MethodTree m = method.get();
    if (!m.rawNode().desc.contains(CONTINUATION)) {
      return false;
    }
    int entry = firstThrowOnFailure(m.instructions());
    return entry >= 0 && entry == mutation.getInstructionIndex();
  }

  private static int firstThrowOnFailure(List<AbstractInsnNode> code) {
    for (int i = 0; i < code.size(); i++) {
      AbstractInsnNode node = code.get(i);
      if (node instanceof MethodInsnNode) {
        MethodInsnNode call = (MethodInsnNode) node;
        if ("kotlin/ResultKt".equals(call.owner)
            && "throwOnFailure".equals(call.name)) {
          return i;
        }
      }
    }
    return -1;
  }
}
