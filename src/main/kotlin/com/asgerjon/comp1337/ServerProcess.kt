package com.asgerjon.comp1337

/** A running (or exited) llama-server process. */
interface ServerProcess {
  /** True while the process has not exited. */
  val isAlive: Boolean

  /** The exit code; only meaningful once [isAlive] is false. */
  fun exitCode(): Int

  /**
   * Stops the process, forcibly if it does not exit in time. Returns
   * true if it exited on the polite request, false if it was killed.
   */
  fun stop(): Boolean
}
