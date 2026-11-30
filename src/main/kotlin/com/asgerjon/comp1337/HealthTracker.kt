package com.asgerjon.comp1337

/**
 * Turns a stream of request outcomes into user notices without spamming:
 * each distinct problem is announced once, a run of timeouts is announced
 * when it reaches [timeoutThreshold], and the first success after a
 * problem announces recovery.
 */
class HealthTracker(private val timeoutThreshold: Int) {
  private var problem: String? = null
  private var timeouts = 0

  init {
    require(timeoutThreshold > 0) {
      "timeoutThreshold must be positive, got $timeoutThreshold"
    }
  }

  /** Records an answered request. */
  @Synchronized
  fun success(): Notice? {
    timeouts = 0
    val previous = problem ?: return null
    problem = null
    return Notice(
      "Model server is answering again (was: $previous)",
      false,
      null,
    )
  }

  /** Records a request that hit [timeoutMs] without an answer. */
  @Synchronized
  fun timeout(timeoutMs: Int): Notice? {
    timeouts += 1
    if (timeouts != timeoutThreshold) return null
    return failure(
      "$timeouts requests in a row got no answer within $timeoutMs ms. " +
        "Raise the timeout, use a smaller model, or check the server.",
      null,
    )
  }

  /** Records a hard failure described by [reason], offering [fix]. */
  @Synchronized
  fun failure(reason: String, fix: Fix?): Notice? {
    if (reason == problem) return null
    problem = reason
    return Notice(reason, true, fix)
  }
}
