package com.asgerjon.comp1337

import java.util.concurrent.TimeUnit

/**
 * A [ServerProcess] backed by an OS process. [stop] asks politely first
 * and kills after [graceMs], or at once if the stopping thread is
 * interrupted: whoever stops a server has already forgotten it, so
 * nobody else would kill it.
 */
class OsProcess(
  private val process: Process,
  private val graceMs: Long,
) : ServerProcess {
  override val isAlive: Boolean get() = process.isAlive

  override fun exitCode(): Int = process.exitValue()

  override fun stop(): Boolean {
    process.destroy()
    val gone = try {
      process.waitFor(graceMs, TimeUnit.MILLISECONDS)
    } catch (e: InterruptedException) {
      process.destroyForcibly()
      throw e
    }
    if (gone) return true
    process.destroyForcibly().waitFor()
    return false
  }
}
