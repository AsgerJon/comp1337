package com.asgerjon.pitkotlin;

import org.pitest.mutationtest.build.InterceptorParameters;
import org.pitest.mutationtest.build.MutationInterceptor;
import org.pitest.mutationtest.build.MutationInterceptorFactory;
import org.pitest.plugin.Feature;

/** Registers {@link UseCloseFilter} with PIT, on by default. */
public final class UseCloseFilterFactory
    implements MutationInterceptorFactory {
  @Override
  public String description() {
    return "Kotlin use {} closeFinally filter";
  }

  @Override
  public Feature provides() {
    return Feature.named("FKOTLINUSECLOSE")
      .withOnByDefault(true)
      .withDescription(
        "Filters removed closeFinally calls from Kotlin's use {}, whose "
          + "only effect is an unobservable resource leak"
      );
  }

  @Override
  public MutationInterceptor createInterceptor(
      InterceptorParameters params) {
    return new UseCloseFilter();
  }
}
