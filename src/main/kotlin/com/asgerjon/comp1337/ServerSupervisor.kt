package com.asgerjon.comp1337

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.locks.ReentrantLock

/**
 * Keeps exactly one managed llama-server running for the current
 * installation and GPU choice, each start with a fresh API key from
 * [keys] and an environment built from [inherited] by
 * [ServerCommand.environment]. Blocking and thread-safe; waiting callers
 * can be interrupted, and an interrupted wait leaves the starting server
 * for the next caller instead of killing it.
 *
 * Failing to start is remembered: the same configuration is not retried
 * until [reset], so a broken install fails loudly once instead of
 * respawning on every keystroke. A server that dies after serving is
 * reported once and restarted by the following call. While held (the
 * user paused comp1337), no server runs and none is started.
 */
class ServerSupervisor(
  private val launcher: ProcessLauncher,
  private val probe: HealthProbe,
  private val ports: PortSource,
  private val keys: KeySource,
  private val inherited: Map<String, String>,
  private val ticker: Ticker,
  private val sleeper: Sleeper,
  private val log: Path,
  private val startupTimeoutMs: Long,
  private val status: StatusBoard,
) {
  private val lock = ReentrantLock()

  @Volatile
  private var current: RunningServer? = null

  @Volatile
  private var failure: Pair<List<String>, String>? = null

  @Volatile
  private var held = false

  /**
   * Access to a ready server for [install] with a [context] of that many
   * tokens, starting one if needed.
   */
  fun access(
    install: Installation,
    gpu: Boolean,
    context: Int,
  ): ServerAccess {
    lock.lockInterruptibly()
    try {
      return locked(install, gpu, context)
    } finally {
      lock.unlock()
    }
  }

  /**
   * Forgets a remembered startup failure, allowing another attempt. It
   * does not wait for the lock: a start that is failing right now is
   * remembered after all.
   */
  fun reset() {
    failure = null
  }

  /**
   * Stops and forgets the server without taking the lock, so neither IDE
   * shutdown nor deleting the downloads waits behind a caller that is
   * waiting for the model to load. That caller then fails, and the next
   * call starts a new server.
   */
  fun stop() {
    val run = current ?: return
    current = null
    run.process.stop()
  }

  /** Like [stop], but only if the server runs the model file [model]. */
  fun stopIfServing(model: Path) {
    val run = current ?: return
    if (run.model != model) return
    current = null
    run.process.stop()
  }

  /**
   * Stops the server and refuses to start one until [release]. Like
   * [stop] it does not wait for the lock.
   */
  fun hold() {
    held = true
    stop()
  }

  /** Ends a [hold] and forgets a remembered startup failure. */
  fun release() {
    held = false
    reset()
  }

  private fun locked(
    install: Installation,
    gpu: Boolean,
    context: Int,
  ): ServerAccess {
    if (held) throw Comp1337Exception(HELD)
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
      if (run.process.isAlive) return run.access()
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
    val apiKey = keys.next()
    val env = ServerCommand.environment(inherited, apiKey)
    val process = launcher.start(argv, env, log)
    val fresh = RunningServer(
      key,
      install.model,
      process,
      "http://127.0.0.1:$port",
      apiKey,
      ticker.nowMs() + startupTimeoutMs,
    )
    current = fresh
    if (held) {
      // The hold came while the process was being launched, so its own
      // stop found nothing to stop.
      stop()
      throw Comp1337Exception(HELD)
    }
    return await(fresh)
  }

  private fun await(run: RunningServer): ServerAccess {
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
        run.markReady(ticker.nowMs())
        status.show(
          StatusKind.READY,
          "llama-server ready at ${run.endpoint}",
        )
        return run.access()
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
    const val HELD = "comp1337 is paused"
  }
}
