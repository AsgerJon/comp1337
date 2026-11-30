package com.asgerjon.comp1337

/** Receives bytes done and total of an install; may throw to cancel. */
fun interface InstallProgress {
  fun update(done: Long, total: Long)
}
