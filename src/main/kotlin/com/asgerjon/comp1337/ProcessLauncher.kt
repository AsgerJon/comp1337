package com.asgerjon.comp1337

import java.nio.file.Path

/**
 * Starts a process from [argv] with exactly the environment [env] (none
 * of the caller's own variables beyond it), sending stdout and stderr
 * to [log].
 */
fun interface ProcessLauncher {
  fun start(
    argv: List<String>,
    env: Map<String, String>,
    log: Path,
  ): ServerProcess
}
