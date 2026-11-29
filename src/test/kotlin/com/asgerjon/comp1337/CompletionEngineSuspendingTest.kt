package com.asgerjon.comp1337

/** The engine contract with fakes that suspend before answering. */
class CompletionEngineSuspendingTest : CompletionEngineContract() {
  override val suspending: Boolean get() = true
}
