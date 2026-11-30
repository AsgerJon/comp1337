package com.asgerjon.comp1337

/** Blocking completion calls; coroutine callers use runInterruptible. */
interface ModelBackend {
  /**
   * Returns the raw completion, or null on timeout. Raises
   * [Comp1337Exception] on any other failure.
   */
  fun complete(prefix: String, suffix: String, config: CompletionConfig):
    String?

  /**
   * Sends a one-off warmup request. Returns false if one was already
   * attempted.
   */
  fun warmupOnce(config: CompletionConfig): Boolean
}
