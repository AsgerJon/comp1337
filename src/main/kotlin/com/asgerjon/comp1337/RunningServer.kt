package com.asgerjon.comp1337

/**
 * A llama-server the supervisor started for [key], reachable at
 * [endpoint] once [ready], and given up on at [deadlineMs] otherwise.
 */
class RunningServer(
  val key: List<String>,
  val process: ServerProcess,
  val endpoint: String,
  val deadlineMs: Long,
) {
  var ready: Boolean = false

  /** When it became ready, by the supervisor's ticker; 0 until then. */
  var readyAtMs: Long = 0
}
