package com.asgerjon.pitkotlin;

import org.pitest.mutationtest.build.InterceptorParameters;
import org.pitest.mutationtest.build.MutationInterceptor;
import org.pitest.mutationtest.build.MutationInterceptorFactory;
import org.pitest.plugin.Feature;

/** Registers {@link SuspendEntryFilter} with PIT, on by default. */
public final class SuspendEntryFilterFactory
    implements MutationInterceptorFactory {
  @Override
  public String description() {
    return "Kotlin suspend entry throwOnFailure filter";
  }

  @Override
  public Feature provides() {
    return Feature.named("FKOTLINSUSPEND")
      .withOnByDefault(true)
      .withDescription(
        "Filters the throwOnFailure call Kotlin emits on entry to a "
          + "suspend state machine, which no test can affect"
      );
  }

  @Override
  public MutationInterceptor createInterceptor(
      InterceptorParameters params) {
    return new SuspendEntryFilter();
  }
}
