package com.asgerjon.comp1337

/** The llama-server command line used by managed mode. */
object ServerCommand {
  /** Context window in tokens; the default 4000+1000 chars fit easily. */
  const val CONTEXT: Int = 8192

  /**
   * Arguments to serve [install] on loopback [port]: one slot, KV-cache
   * reuse for successive keystrokes, and all layers on the GPU when
   * [gpu] is set (no layers otherwise).
   */
  fun argv(install: Installation, port: Int, gpu: Boolean): List<String> =
    listOf(
      install.executable.toString(),
      "-m", install.model.toString(),
      "--host", "127.0.0.1",
      "--port", port.toString(),
      "-c", CONTEXT.toString(),
      "-np", "1",
      "-ngl", if (gpu) "999" else "0",
      "-b", "1024",
      "-ub", "1024",
      "--cache-reuse", "256",
    )
}
