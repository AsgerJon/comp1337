package com.asgerjon.comp1337

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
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
 *
 * A server can be stopped at any moment from another thread, without
 * waiting for a caller that is starting one or waiting for the model
 * to load. Such a stop is never missed and never taken for a failure:
 * - whoever stops a server forgets it first and kills it after, so a
 *   caller that finds the process dead and still remembered knows that
 *   it died by itself;
 * - every stop is counted ([stops]). A caller says what the count was
 *   when it decided to ask, and if it has moved by the time the caller
 *   is let in, or has launched a process, the stop came while there
 *   was nothing to stop yet: the caller gives up and stops the process
 *   itself;
 * - while the files a server runs from are being deleted
 *   ([whileStopped], [whileNotServing]), no server is started from
 *   them, and the count moves again when that is over.
 * Callers that run into a stop get [ServerStopped].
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

  private val current = AtomicReference<RunningServer?>()

  @Volatile
  private var failure: Pair<List<String>, String>? = null

  @Volatile
  private var held = false

  private val stops = AtomicInteger()

  /** Taken by whoever deletes what a server runs from, one at a time. */
  private val deleting = Any()

  /** Whether every downloaded file is being deleted right now. */
  @Volatile
  private var closed = false

  /** The model file that is being deleted right now, if one is. */
  @Volatile
  private var removing: Path? = null

  /**
   * Access to a ready server for [install] with a [context] of that many
   * tokens, starting one if needed.
   */
  fun access(
    install: Installation,
    gpu: Boolean,
    context: Int,
  ): ServerAccess = access(install, gpu, context, stops.get())

  /**
   * Like the other [access], for a caller that looked at [install]'s
   * files when the count of [stops] was [seen]: if a server was stopped
   * since, the files may be gone, and none is started.
   */
  fun access(
    install: Installation,
    gpu: Boolean,
    context: Int,
    seen: Int,
  ): ServerAccess {
    lock.lockInterruptibly()
    try {
      return locked(install, gpu, context, seen)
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

  /** How many times a server was stopped on purpose so far. */
  fun stops(): Int = stops.get()

  /**
   * Stops and forgets the server without taking the lock, so nothing
   * waits behind a caller that is waiting for the model to load. That
   * caller gives up, and so does one that is launching a server right
   * now; the next call starts a new one.
   */
  fun stop() {
    stops.incrementAndGet()
    val run = current.getAndSet(null) ?: return
    run.process.stop()
  }

  /**
   * Like [stop], but a server that is up is only stopped if it runs
   * the model file [model].
   */
  fun stopIfServing(model: Path) {
    stops.incrementAndGet()
    val run = current.getAndUpdate { if (it?.model == model) null else it }
      ?: return
    if (run.model == model) run.process.stop()
  }

  /**
   * Stops the server and refuses to start one until [release]. Like
   * [stop] it does not wait for the lock.
   */
  fun hold() {
    held = true
    stop()
  }

  /**
   * Runs [work] with the server stopped and none being started, as for
   * deleting everything a server runs from. It does not wait for the
   * lock. A caller that looked at the files before or while [work] ran
   * starts nothing from them: the count of [stops] moves before and
   * after.
   */
  fun <T> whileStopped(work: () -> T): T = synchronized(deleting) {
    closed = true
    try {
      stop()
      work()
    } finally {
      stops.incrementAndGet()
      closed = false
    }
  }

  /**
   * Like [whileStopped] for deleting the one model file [model]: a
   * server that is up stays up unless it runs that model.
   */
  fun <T> whileNotServing(model: Path, work: () -> T): T =
    synchronized(deleting) {
      removing = model
      try {
        stopIfServing(model)
        work()
      } finally {
        stops.incrementAndGet()
        removing = null
      }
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
    seen: Int,
  ): ServerAccess {
    if (held) throw ServerStopped(HELD)
    if (closed || install.model == removing || stops.get() != seen) {
      throw ServerStopped(STOPPED)
    }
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
    val run = current.get()
    if (run != null && run.key == key) {
      if (!run.ready) return await(run)
      val alive = run.process.isAlive
      if (current.get() !== run) throw ServerStopped(STOPPED)
      if (alive) return run.access()
      current.compareAndSet(run, null)
      throw Comp1337Exception(
        "llama-server exited with code ${run.process.exitCode()}; it " +
          "restarts on the next request. Log $log: ${tail()}"
      )
    }
    if (run != null) {
      current.compareAndSet(run, null)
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
    val process = try {
      launcher.start(argv, env, log)
    } catch (e: Comp1337Exception) {
      // If the files went away under it, that is why.
      if (stops.get() != seen) throw ServerStopped(STOPPED)
      throw e
    }
    val fresh = RunningServer(
      key,
      install.model,
      process,
      "http://127.0.0.1:$port",
      apiKey,
      ticker.nowMs() + startupTimeoutMs,
    )
    current.set(fresh)
    if (held) {
      // The hold came while the process was being launched, so its own
      // stop found nothing to stop.
      stop()
      throw ServerStopped(HELD)
    }
    if (stops.get() != seen) {
      // So did this stop.
      stop()
      throw ServerStopped(STOPPED)
    }
    return await(fresh)
  }

  private fun await(run: RunningServer): ServerAccess {
    while (true) {
      // The process first, then whether it is still remembered: a
      // server that was stopped is forgotten before it is killed.
      val alive = run.process.isAlive
      if (current.get() !== run) throw ServerStopped(STOPPED)
      if (!alive) {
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
        if (current.get() !== run) throw ServerStopped(STOPPED)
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
    current.compareAndSet(run, null)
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
    const val STOPPED = "llama-server was stopped"
  }
}
