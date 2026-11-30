package com.asgerjon.comp1337

/** Something that can fill in the middle of a [Prompt]. */
interface CompletionModel {
  /**
   * Returns the raw completion, or null on timeout. Raises
   * [Comp1337Exception] on any other failure.
   */
  suspend fun complete(
    prompt: Prompt,
    config: CompletionConfig,
  ): Completion?

  /**
   * Primes the model once per IDE session. Returns true if this call
   * did the warmup, false if one was already attempted.
   */
  suspend fun warmupOnce(
    prompt: Prompt,
    config: CompletionConfig,
  ): Boolean
}
