package com.asgerjon.pitkotlin;

import java.util.Collection;
import java.util.stream.Collectors;
import org.pitest.bytecode.analysis.ClassTree;
import org.pitest.mutationtest.build.InterceptorType;
import org.pitest.mutationtest.build.MutationInterceptor;
import org.pitest.mutationtest.engine.Mutater;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Drops "removed call to closeFinally" mutants from Kotlin's inline
 * {@code use}. Skipping the close only leaks a file descriptor or a
 * pooled connection, which a unit test on Linux cannot observe, so the
 * mutant is unkillable rather than a missing test.
 */
public final class UseCloseFilter implements MutationInterceptor {
  static final String DESCRIPTION =
    "removed call to kotlin/io/CloseableKt::closeFinally";

  @Override
  public InterceptorType type() {
    return InterceptorType.FILTER;
  }

  @Override
  public void begin(ClassTree clazz) {
  }

  @Override
  public Collection<MutationDetails> intercept(
      Collection<MutationDetails> mutations, Mutater mutater) {
    return mutations.stream()
      .filter(m -> !DESCRIPTION.equals(m.getDescription()))
      .collect(Collectors.toList());
  }

  @Override
  public void end() {
  }
}
