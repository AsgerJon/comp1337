package com.asgerjon.comp1337

/** The engine contract with fakes that answer without suspending. */
class CompletionEngineImmediateTest : CompletionEngineContract() {
  override val suspending: Boolean get() = false
}
