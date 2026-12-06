package com.asgerjon.comp1337

import java.io.Closeable
import java.io.IOException

/**
 * A range request in flight: what to close to give it up ([body], which
 * is the wait for the answer or the answer being read), and when it
 * last delivered anything, by [clock], counted from [sinceMs]. Closing
 * it from another thread makes the worker's wait or next read fail,
 * which is how a stalled piece is abandoned.
 */
class OpenRange(
  private val body: Closeable,
  private val clock: Ticker,
  sinceMs: Long,
) {
  @Volatile
  private var lastMs: Long = sinceMs

  /** Whether [close] was called: the request was given up on. */
  @Volatile
  var abandoned: Boolean = false
    private set

  /** Records that bytes just arrived. */
  fun touch() {
    lastMs = clock.nowMs()
  }

  /** Whether nothing arrived for at least [limitMs] before [nowMs]. */
  fun stalledAt(nowMs: Long, limitMs: Long): Boolean =
    nowMs - lastMs >= limitMs

  /**
   * Abandons the request. A failure to close is ignored: the reader is
   * being cut off on purpose, and nothing waits on the close itself.
   */
  fun close() {
    abandoned = true
    try {
      body.close()
    } catch (_: IOException) {
      // Already broken, which is what closing it was for.
    }
  }
}
