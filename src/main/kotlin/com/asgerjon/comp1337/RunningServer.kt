package com.asgerjon.comp1337

/**
 * A llama-server the supervisor started for [key], reachable at
 * [endpoint] with [apiKey] once [ready], and given up on at [deadlineMs]
 * otherwise.
 */
class RunningServer(
  val key: List<String>,
  val process: ServerProcess,
  val endpoint: String,
  private val apiKey: String,
  val deadlineMs: Long,
) {
  var ready: Boolean = false
    private set

  private var readyAtMs: Long = 0

  /** Marks it ready as of [nowMs], by the supervisor's ticker. */
  fun markReady(nowMs: Long) {
    ready = true
    readyAtMs = nowMs
  }

  /** What callers need to use it; only meaningful once [ready]. */
  fun access(): ServerAccess = ServerAccess(endpoint, apiKey, readyAtMs)
}
