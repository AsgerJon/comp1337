package com.asgerjon.comp1337

/** The llama-server command line and environment used by managed mode. */
object ServerCommand {
  /** The variable llama-server reads its API key from. */
  const val API_KEY_ENV: String = "LLAMA_API_KEY"

  /**
   * Arguments to serve [install] on loopback [port] with a [context] of
   * that many tokens: one slot, KV-cache reuse for successive keystrokes
   * and the history library, and all layers on the GPU when [gpu] is
   * set (no layers otherwise).
   *
   * Locked down for a machine with other users and a browser: no
   * `/slots` (it shows the prompts being processed), no web UI, and no
   * cross-origin requests, so web pages cannot use the server. The API
   * key comes from [environment], since arguments are visible to every
   * user in the process list.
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
      "--no-slots",
      "--no-webui",
      "--cors-origins", "localhost",
    )

  /**
   * The server's environment: [inherited] without any `LLAMA_` variable
   * (llama-server reads most options from those, and a stray one could
   * turn an endpoint or a tool back on), plus [apiKey]. Other variables,
   * like the GPU runtimes' device selection, pass through.
   */
  fun environment(
    inherited: Map<String, String>,
    apiKey: String,
  ): Map<String, String> =
    inherited.filterKeys { !it.startsWith("LLAMA_", ignoreCase = true) } +
      (API_KEY_ENV to apiKey)
}
