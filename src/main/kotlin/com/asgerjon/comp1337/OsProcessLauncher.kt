package com.asgerjon.comp1337

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/** Launches real OS processes, truncating the log on every start. */
class OsProcessLauncher(private val graceMs: Long) : ProcessLauncher {
  override fun start(
    argv: List<String>,
    env: Map<String, String>,
    log: Path,
  ): ServerProcess {
    Files.createDirectories(log.parent)
    val builder = ProcessBuilder(argv)
      .redirectErrorStream(true)
      .redirectOutput(log.toFile())
    val environment = builder.environment()
    environment.clear()
    environment.putAll(env)
    val process = try {
      builder.start()
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot start ${argv.first()}: $e", e)
    }
    return OsProcess(process, graceMs)
  }
}
