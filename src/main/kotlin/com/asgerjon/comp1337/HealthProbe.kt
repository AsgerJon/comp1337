package com.asgerjon.comp1337

/** Asks a llama-server whether its model is loaded. */
fun interface HealthProbe {
  /**
   * True once the server at [endpoint] can serve requests, false while
   * it is still starting. Raises [Comp1337Exception] if whatever answers
   * is clearly not a llama-server.
   */
  fun isReady(endpoint: String): Boolean
}
