package com.asgerjon.comp1337

/** The llama-server command line used by managed mode. */
object ServerCommand {
  /**
   * Arguments to serve [install] on loopback [port] with a [context] of
   * that many tokens: one slot, KV-cache reuse for successive keystrokes
   * and the history library, and all layers on the GPU when [gpu] is
   * set (no layers otherwise).
   */
  fun argv(
    install: Installation,
    port: Int,
    gpu: Boolean,
    context: Int,
  ): List<String> =
    listOf(
      install.executable.toString(),
      "-m", install.model.toString(),
      "--host", "127.0.0.1",
      "--port", port.toString(),
      "-c", context.toString(),
      "-np", "1",
      "-ngl", if (gpu) "999" else "0",
      "-b", "1024",
      "-ub", "1024",
      "--cache-reuse", "256",
    )
}
