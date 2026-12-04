package com.asgerjon.comp1337

import java.io.Closeable
import java.io.IOException

/**
 * A range request in flight: the [body] being read, and when it last
 * delivered bytes, by [clock]. Closing it from another thread makes the
 * reader's next read fail, which is how a stalled or cancelled piece is
 * abandoned.
 */
class OpenRange(private val body: Closeable, private val clock: Ticker) {
  @Volatile
  private var lastMs: Long = clock.nowMs()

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
    try {
      body.close()
    } catch (_: IOException) {
      // Already broken, which is what closing it was for.
    }
  }
}
