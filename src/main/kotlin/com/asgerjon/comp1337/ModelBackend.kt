package com.asgerjon.comp1337

/** Blocking completion calls; coroutine callers use runInterruptible. */
interface ModelBackend {
  /**
   * Returns the raw completion, or null on timeout. Raises
   * [Comp1337Exception] on any other failure.
   */
  fun complete(prompt: Prompt, config: CompletionConfig): Completion?

  /**
   * Sends a one-off warmup request. Returns false if one was already
   * attempted.
   */
  fun warmupOnce(prompt: Prompt, config: CompletionConfig): Boolean
}
