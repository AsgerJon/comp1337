package com.asgerjon.comp1337

/** Something that can fill in the middle between a prefix and suffix. */
interface CompletionModel {
  /**
   * Returns the raw completion, or null on timeout. Raises
   * [Comp1337Exception] on any other failure.
   */
  suspend fun complete(
    prefix: String,
    suffix: String,
    config: CompletionConfig,
  ): String?

  /**
   * Primes the model once per IDE session. Returns true if this call
   * did the warmup, false if one was already attempted.
   */
  suspend fun warmupOnce(config: CompletionConfig): Boolean
}
