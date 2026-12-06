package com.asgerjon.comp1337

/** A scriptable [ServerProcess] that counts stop requests. */
class FakeProcess(var alive: Boolean, var code: Int) : ServerProcess {
  var stops: Int = 0

  /** Runs each time somebody looks whether the process is alive. */
  var onAlive: () -> Unit = {}

  override val isAlive: Boolean
    get() {
      val was = alive
      onAlive()
      return was
    }

  override fun exitCode(): Int = code

  override fun stop(): Boolean {
    stops += 1
    alive = false
    return true
  }
}
