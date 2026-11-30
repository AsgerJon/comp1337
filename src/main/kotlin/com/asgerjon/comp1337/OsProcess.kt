package com.asgerjon.comp1337

import java.util.concurrent.TimeUnit

/**
 * A [ServerProcess] backed by an OS process. [stop] asks politely first
 * and kills after [graceMs].
 */
class OsProcess(
  private val process: Process,
  private val graceMs: Long,
) : ServerProcess {
  override val isAlive: Boolean get() = process.isAlive

  override fun exitCode(): Int = process.exitValue()

  override fun stop(): Boolean {
    process.destroy()
    if (process.waitFor(graceMs, TimeUnit.MILLISECONDS)) return true
    process.destroyForcibly().waitFor()
    return false
  }
}
