package com.asgerjon.comp1337

/** A millisecond clock, injectable for tests. */
fun interface Ticker {
  fun nowMs(): Long
}
