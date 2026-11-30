package com.asgerjon.comp1337

import java.nio.file.Path

/** Starts a process from [argv], sending stdout and stderr to [log]. */
fun interface ProcessLauncher {
  fun start(argv: List<String>, log: Path): ServerProcess
}
