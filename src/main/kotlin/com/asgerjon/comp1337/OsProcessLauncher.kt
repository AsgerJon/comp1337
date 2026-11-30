package com.asgerjon.comp1337

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Launches real OS processes, truncating the log on every start. */
class OsProcessLauncher(private val graceMs: Long) : ProcessLauncher {
  override fun start(argv: List<String>, log: Path): ServerProcess {
    Files.createDirectories(log.parent)
    val process = try {
      ProcessBuilder(argv)
        .redirectErrorStream(true)
        .redirectOutput(log.toFile())
        .start()
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot start ${argv.first()}: $e", e)
    }
    return OsProcess(process, graceMs)
  }
}
