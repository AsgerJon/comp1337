package com.asgerjon.comp1337

/** An interruptible pause, injectable for tests. */
fun interface Sleeper {
  fun sleep(ms: Long)
}
