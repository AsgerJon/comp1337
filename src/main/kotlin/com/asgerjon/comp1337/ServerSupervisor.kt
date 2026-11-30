package com.asgerjon.comp1337

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.locks.ReentrantLock

/**
 * Keeps exactly one managed llama-server running for the current
 * installation and GPU choice. Blocking and thread-safe; waiting callers
 * can be interrupted, and an interrupted wait leaves the starting server
 * for the next caller instead of killing it.
 *
 * Failing to start is remembered: the same configuration is not retried
 * until [reset], so a broken install fails loudly once instead of
 * respawning on every keystroke. A server that dies after serving is
 * reported once and restarted by the following call.
 */
class ServerSupervisor(
  private val launcher: ProcessLauncher,
  private val probe: HealthProbe,
  private val ports: PortSource,
  private val ticker: Ticker,
  private val sleeper: Sleeper,
  private val log: Path,
  private val startupTimeoutMs: Long,
  private val status: StatusBoard,
) {
  private val lock = ReentrantLock()

  @Volatile
  private var current: RunningServer? = null

  private var failure: Pair<List<String>, String>? = null

  /**
   * A ready server's endpoint for [install] with a [context] of that many
   * tokens, starting one if needed.
   */
  fun endpoint(install: Installation, gpu: Boolean, context: Int): String {
    lock.lockInterruptibly()
    try {
      return locked(install, gpu, context)
    } finally {
      lock.unlock()
    }
  }

  /**
   * When the current server became ready, or 0 if there is none ready.
   * Racing a crash at worst reports 0, which reads as long ago.
   */
  fun readySinceMs(): Long {
    val run = current ?: return 0
    return run.readyAtMs
  }

  /** Forgets a remembered startup failure, allowing another attempt. */
  fun reset() {
    lock.lockInterruptibly()
    try {
      failure = null
    } finally {
      lock.unlock()
    }
  }

  /**
   * Stops the server without taking the lock, so IDE shutdown never waits
   * behind a caller that is waiting for the model to load.
   */
  fun stop() {
    val run = current ?: return
    run.process.stop()
  }

  private fun locked(
    install: Installation,
    gpu: Boolean,
    context: Int,
  ): String {
    val key = listOf(
      install.executable.toString(),
      install.model.toString(),
      gpu.toString(),
      context.toString(),
    )
    val failed = failure
    if (failed != null && failed.first == key) {
      throw Comp1337Exception(failed.second)
    }
    val run = current
    if (run != null && run.key == key) {
      if (!run.ready) return await(run)
      if (run.process.isAlive) return run.endpoint
      current = null
      throw Comp1337Exception(
        "llama-server exited with code ${run.process.exitCode()}; it " +
          "restarts on the next request. Log $log: ${tail()}"
      )
    }
    if (run != null) {
      current = null
      run.process.stop()
    }
    val port = ports.next()
    status.show(
      StatusKind.STARTING,
      "Loading ${install.model.fileName} on port $port",
    )
    val argv = ServerCommand.argv(install, port, gpu, context)
    val process = launcher.start(argv, log)
    val fresh = RunningServer(
      key,
      process,
      "http://127.0.0.1:$port",
      ticker.nowMs() + startupTimeoutMs,
    )
    current = fresh
    return await(fresh)
  }

  private fun await(run: RunningServer): String {
    while (true) {
      if (!run.process.isAlive) {
        throw failure(
          run,
          "llama-server exited with code ${run.process.exitCode()} " +
            "during startup. Log $log: ${tail()}",
        )
      }
      val ready = try {
        probe.isReady(run.endpoint)
      } catch (e: Comp1337Exception) {
        run.process.stop()
        throw failure(run, e.reason)
      }
      if (ready) {
        run.ready = true
        run.readyAtMs = ticker.nowMs()
        status.show(
          StatusKind.READY,
          "llama-server ready at ${run.endpoint}",
        )
        return run.endpoint
      }
      if (ticker.nowMs() >= run.deadlineMs) {
        run.process.stop()
        throw failure(
          run,
          "llama-server was not ready within " +
            "${startupTimeoutMs / 1000} s. Log $log: ${tail()}",
        )
      }
      sleeper.sleep(POLL_MS)
    }
  }

  private fun failure(run: RunningServer, reason: String): Exception {
    current = null
    failure = run.key to reason
    return Comp1337Exception(reason)
  }

  private fun tail(): String {
    if (!Files.isRegularFile(log)) return "(no log yet)"
    // Only read on failure, so reading the whole log is fine.
    val text = String(Files.readAllBytes(log), StandardCharsets.UTF_8)
    return text.replace(Regex("\\s+"), " ").trim().takeLast(TAIL_CHARS)
  }

  private companion object {
    const val POLL_MS = 250L
    const val TAIL_CHARS = 400
  }
}
