package com.asgerjon.comp1337

/** Receives the byte count of a download so far; may throw to cancel. */
fun interface ByteProgress {
  fun bytes(soFar: Long)
}
