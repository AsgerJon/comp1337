package com.asgerjon.comp1337

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerSupervisorTest {
  @TempDir
  lateinit var dir: Path

  private val launches = mutableListOf<List<String>>()
  private val envs = mutableListOf<Map<String, String>>()
  private var keyCount = 0
  private val logs = mutableListOf<Path>()
  private val processes = ArrayDeque<FakeProcess>()
  private var launchFailure: Comp1337Exception? = null
  private var ready: (String) -> Boolean = { true }
  private val probes = mutableListOf<String>()
  private var now = 1_000L
  private val sleeps = mutableListOf<Long>()
  private var sleeper: (Long) -> Unit = {
    sleeps += it
    now += it
  }
  private var nextPort = 5000
  private var onLaunch: () -> Unit = {}
  private val board = StatusBoard()
  private val shown = mutableListOf<String>()

  init {
    board.listen { shown += "${it.kind.label}: ${it.detail}" }
  }

  private val log: Path get() = dir.resolve("logs/server.log")

  private val supervisor by lazy {
    ServerSupervisor(
      { argv, env, l ->
        launches += argv
        envs += env
        logs.add(l)
        onLaunch()
        launchFailure?.let { throw it }
        processes.removeFirst()
      },
      {
        probes += it
        ready(it)
      },
      { nextPort++ },
      { "key${keyCount++}" },
      mapOf("PATH" to "/bin", "llama_arg_tools" to "all"),
      { now },
      { sleeper(it) },
      log,
      1_000,
      board,
    )
  }

  private val install =
    Installation(Path.of("/srv/ls"), Path.of("/m/a.gguf"))

  private fun proc(): FakeProcess = FakeProcess(true, 0).also {
    processes += it
  }

  private fun script(vararg answers: Boolean): (String) -> Boolean {
    val queue = ArrayDeque(answers.toList())
    return { queue.removeFirst() }
  }

  private fun refused(gpu: Boolean = true): String =
    assertFailsWith<Comp1337Exception> {
      supervisor.access(install, gpu, 4096)
    }.reason

  /** The reason of a refusal that is a stop on purpose, not a problem. */
  private fun stopped(gpu: Boolean = true): String =
    assertFailsWith<ServerStopped> {
      supervisor.access(install, gpu, 4096)
    }.reason

  @Test
  fun startsTheServerAndWaitsUntilReady() {
    proc()
    ready = script(false, false, true)
    assertEquals(
      "http://127.0.0.1:5000",
      supervisor.access(install, true, 4096).endpoint,
    )
    assertEquals(
      ServerCommand.argv(install, 5000, true, 4096),
      launches.single(),
    )
    assertEquals(log, logs.single())
    assertEquals(listOf(250L, 250L), sleeps)
    assertEquals(List(3) { "http://127.0.0.1:5000" }, probes)
    assertEquals(
      listOf(
        "starting: Loading a.gguf on port 5000",
        "ready: llama-server ready at http://127.0.0.1:5000",
      ),
      shown,
    )
  }

  @Test
  fun readinessIsTimestamped() {
    proc()
    ready = script(false, false, true)
    assertEquals(1_500, supervisor.access(install, true, 4096).readyAtMs)
    now = 9_000
    assertEquals(1_500, supervisor.access(install, true, 4096).readyAtMs)
  }

  @Test
  fun everyStartGetsItsOwnKeyInItsEnvironmentOnly() {
    proc()
    proc()
    val first = supervisor.access(install, true, 4096)
    assertEquals("key0", first.apiKey)
    assertEquals("key0", supervisor.access(install, true, 4096).apiKey)
    assertEquals("key1", supervisor.access(install, false, 4096).apiKey)
    assertEquals(
      listOf(
        mapOf("PATH" to "/bin", "LLAMA_API_KEY" to "key0"),
        mapOf("PATH" to "/bin", "LLAMA_API_KEY" to "key1"),
      ),
      envs,
    )
    assertTrue(launches.flatten().none { it.startsWith("key") })
  }

  @Test
  fun aReadyServerIsReused() {
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(
      "http://127.0.0.1:5000",
      supervisor.access(install, true, 4096).endpoint,
    )
    assertEquals(1, launches.size)
    assertEquals(1, probes.size)
  }

  @Test
  fun changingTheConfigurationReplacesTheServer() {
    val first = proc()
    proc()
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(
      "http://127.0.0.1:5001",
      supervisor.access(install, false, 4096).endpoint,
    )
    assertEquals(1, first.stops)
    assertEquals(ServerCommand.argv(install, 5001, false, 4096), launches[1])
    val other = Installation(Path.of("/srv/ls"), Path.of("/m/b.gguf"))
    assertEquals(
      "http://127.0.0.1:5002",
      supervisor.access(other, false, 4096).endpoint,
    )
    assertEquals(3, launches.size)
  }

  @Test
  fun exitingDuringStartupFailsWithTheLogTail() {
    proc().apply {
      alive = false
      code = 3
    }
    Files.createDirectories(log.parent)
    Files.writeString(log, "line one\n\n  line   two\n")
    assertEquals(
      "llama-server exited with code 3 during startup. Log $log: " +
        "line one line two",
      refused(),
    )
  }

  @Test
  fun aStartupFailureIsRememberedUntilReset() {
    proc().alive = false
    val reason = refused()
    assertEquals(reason, refused())
    assertEquals(1, launches.size)
    proc()
    supervisor.access(install, false, 4096)
    assertEquals(2, launches.size)
    supervisor.reset()
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(3, launches.size)
  }

  @Test
  fun aServerThatNeverBecomesReadyIsStopped() {
    val p = proc()
    ready = { false }
    assertEquals(
      "llama-server was not ready within 1 s. Log $log: (no log yet)",
      refused(),
    )
    assertEquals(1, p.stops)
    assertEquals(List(4) { 250L }, sleeps)
  }

  @Test
  fun somethingElseOnThePortIsStoppedAndRemembered() {
    val p = proc()
    ready = { throw Comp1337Exception("HTTP 404 from x") }
    assertEquals("HTTP 404 from x", refused())
    assertEquals(1, p.stops)
    assertEquals("HTTP 404 from x", refused())
    assertEquals(1, launches.size)
  }

  @Test
  fun aCrashAfterServingIsReportedOnceThenRestarted() {
    val p = proc()
    supervisor.access(install, true, 4096)
    p.alive = false
    p.code = 9
    assertEquals(
      "llama-server exited with code 9; it restarts on the next " +
        "request. Log $log: (no log yet)",
      refused(),
    )
    proc()
    assertEquals(
      "http://127.0.0.1:5001",
      supervisor.access(install, true, 4096).endpoint,
    )
  }

  @Test
  fun anInterruptedWaitKeepsTheStartingServer() {
    proc()
    ready = script(false, true)
    sleeper = { throw InterruptedException("typed again") }
    assertFailsWith<InterruptedException> {
      supervisor.access(install, true, 4096)
    }
    sleeper = { sleeps += it }
    assertEquals(
      "http://127.0.0.1:5000",
      supervisor.access(install, true, 4096).endpoint,
    )
    assertEquals(1, launches.size)
    assertEquals(2, probes.size)
  }

  @Test
  fun stopStopsAndForgetsTheServerAndToleratesNone() {
    supervisor.stop()
    val p = proc()
    supervisor.access(install, true, 4096)
    supervisor.stop()
    supervisor.stop()
    assertEquals(1, p.stops)
    proc()
    assertEquals(
      "http://127.0.0.1:5001",
      supervisor.access(install, true, 4096).endpoint,
    )
  }

  @Test
  fun aServerIsOnlyStoppedForTheModelItRuns() {
    supervisor.stopIfServing(Path.of("/m/a.gguf"))
    val p = proc()
    supervisor.access(install, true, 4096)
    supervisor.stopIfServing(Path.of("/m/b.gguf"))
    assertEquals(0, p.stops)
    supervisor.access(install, true, 4096)
    assertEquals(1, launches.size)
    supervisor.stopIfServing(Path.of("/m/a.gguf"))
    assertEquals(1, p.stops)
    proc()
    assertEquals(
      "http://127.0.0.1:5001",
      supervisor.access(install, true, 4096).endpoint,
    )
  }

  @Test
  fun holdingStopsTheServerAndStartsNoneUntilReleased() {
    supervisor.hold()
    supervisor.release()
    val p = proc()
    supervisor.access(install, true, 4096)
    supervisor.hold()
    assertEquals(1, p.stops)
    assertEquals("comp1337 is paused", stopped())
    assertEquals("comp1337 is paused", stopped(gpu = false))
    assertEquals(1, launches.size)
    supervisor.release()
    proc()
    assertEquals(
      "http://127.0.0.1:5001",
      supervisor.access(install, true, 4096).endpoint,
    )
  }

  @Test
  fun releasingForgetsARememberedFailure() {
    proc().alive = false
    val reason = refused()
    assertEquals(reason, refused())
    supervisor.hold()
    supervisor.release()
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(2, launches.size)
  }

  @Test
  fun aHoldDuringTheLaunchStopsTheNewServer() {
    val p = proc()
    onLaunch = { supervisor.hold() }
    assertEquals("comp1337 is paused", stopped())
    assertEquals(1, p.stops)
    assertTrue(probes.isEmpty())
    onLaunch = {}
    supervisor.release()
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(2, launches.size)
  }

  @Test
  fun aHoldWhileTheModelLoadsEndsTheWait() {
    val p = proc()
    ready = { false }
    sleeper = { supervisor.hold() }
    assertEquals("llama-server was stopped", stopped())
    assertEquals(1, p.stops)
    assertEquals("comp1337 is paused", stopped())
    ready = { true }
    supervisor.release()
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(2, launches.size)
  }

  @Test
  fun aStopDuringTheLaunchStopsTheNewServer() {
    val p = proc()
    onLaunch = { supervisor.stop() }
    assertEquals("llama-server was stopped", stopped())
    assertEquals(1, p.stops)
    assertFalse(p.alive)
    assertTrue(probes.isEmpty())
    onLaunch = {}
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(2, launches.size)
  }

  @Test
  fun aLaunchThatFailsUnderAStopIsNotAProblem() {
    launchFailure = Comp1337Exception("Cannot start /srv/ls")
    onLaunch = { supervisor.stop() }
    assertEquals("llama-server was stopped", stopped())
    onLaunch = {}
    assertEquals("Cannot start /srv/ls", refused())
  }

  @Test
  fun aStopWhileTheModelLoadsIsNotAFailedStart() {
    val p = proc()
    ready = { false }
    sleeper = { supervisor.stop() }
    assertEquals("llama-server was stopped", stopped())
    assertEquals(1, p.stops)
    // Nothing was remembered: the same server may be started again.
    ready = { true }
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(2, launches.size)
  }

  @Test
  fun aServerStoppedWhileItAnswersItsProbeIsNotReady() {
    val p = proc()
    ready = {
      supervisor.stop()
      true
    }
    assertEquals("llama-server was stopped", stopped())
    assertEquals(1, p.stops)
    assertEquals(listOf("starting: Loading a.gguf on port 5000"), shown)
  }

  @Test
  fun aReadyServerStoppedJustNowIsNotReportedAsDead() {
    val p = proc()
    supervisor.access(install, true, 4096)
    // The stop comes between the look at the process and the answer.
    p.onAlive = { supervisor.stop() }
    assertEquals("llama-server was stopped", stopped())
    p.onAlive = {}
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(2, launches.size)
  }

  @Test
  fun stopsAreCounted() {
    assertEquals(0, supervisor.stops())
    supervisor.stop()
    assertEquals(1, supervisor.stops())
    supervisor.stopIfServing(Path.of("/m/a.gguf"))
    assertEquals(2, supervisor.stops())
    supervisor.hold()
    assertEquals(3, supervisor.stops())
  }

  @Test
  fun aCallerThatLookedBeforeAStopStartsNothing() {
    val seen = supervisor.stops()
    supervisor.stop()
    assertFailsWith<ServerStopped> {
      supervisor.access(install, true, 4096, seen)
    }
    assertTrue(launches.isEmpty())
    proc()
    supervisor.access(install, true, 4096, supervisor.stops())
    assertEquals(1, launches.size)
  }

  @Test
  fun whileEverythingIsDeletedNoServerRunsOrStarts() {
    val p = proc()
    supervisor.access(install, true, 4096)
    val before = supervisor.stops()
    var during = 0
    val result = supervisor.whileStopped {
      assertEquals(1, p.stops)
      assertEquals("llama-server was stopped", stopped())
      during = supervisor.stops()
      "deleted"
    }
    assertEquals("deleted", result)
    assertEquals(1, launches.size)
    // The count moved when it began and when it was over.
    assertEquals(before + 1, during)
    assertEquals(before + 2, supervisor.stops())
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(2, launches.size)
  }

  @Test
  fun deletingThatFailsStillLetsServersStartAgain() {
    assertFailsWith<IllegalStateException> {
      supervisor.whileStopped { error("disk trouble") }
    }
    assertFailsWith<IllegalStateException> {
      supervisor.whileNotServing(install.model) { error("disk trouble") }
    }
    proc()
    supervisor.access(install, true, 4096)
    assertEquals(1, launches.size)
  }

  @Test
  fun whileAModelIsDeletedOnlyThatModelIsKeptFromStarting() {
    val other = Installation(Path.of("/srv/ls"), Path.of("/m/b.gguf"))
    val p = proc()
    supervisor.access(install, true, 4096)
    val before = supervisor.stops()
    // Deleting another model leaves the running server alone.
    assertEquals(
      "kept",
      supervisor.whileNotServing(other.model) {
        supervisor.access(install, true, 4096)
        "kept"
      },
    )
    assertEquals(0, p.stops)
    assertEquals(before + 2, supervisor.stops())
    // Deleting the model it runs stops it, and starts none from it.
    val q = proc()
    supervisor.whileNotServing(install.model) {
      assertEquals(1, p.stops)
      assertEquals("llama-server was stopped", stopped())
      // A server for another model may start meanwhile.
      supervisor.access(other, true, 4096)
    }
    assertEquals(0, q.stops)
    assertEquals(2, launches.size)
  }

  @Test
  fun launchFailuresPropagateAndAreRetried() {
    launchFailure = Comp1337Exception("Cannot start /srv/ls")
    assertEquals("Cannot start /srv/ls", refused())
    assertEquals("Cannot start /srv/ls", refused())
    assertEquals(2, launches.size)
  }

  private fun fromAnotherThread(block: () -> Unit) {
    val outcome = AtomicReference<Throwable?>()
    val worker = thread {
      try {
        block()
      } catch (t: Throwable) {
        outcome.set(t)
      }
    }
    // A minute: a free lock is taken at once, however slow the
    // machine, and a held one never.
    worker.join(60_000)
    assertFalse(worker.isAlive, "the lock was not released")
    val failure = outcome.get()
    if (failure != null && failure !is Comp1337Exception) throw failure
  }

  @Test
  fun theLockIsReleasedAfterSuccessAndFailure() {
    proc()
    supervisor.access(install, true, 4096)
    fromAnotherThread { supervisor.access(install, true, 4096) }
    proc().alive = false
    refused(gpu = false)
    fromAnotherThread { supervisor.access(install, false, 4096) }
    supervisor.reset()
    fromAnotherThread { supervisor.reset() }
  }

  @Test
  fun anInterruptedCallerDoesNotWaitForTheLock() {
    Thread.currentThread().interrupt()
    assertFailsWith<InterruptedException> {
      supervisor.access(install, true, 4096)
    }
    assertTrue(launches.isEmpty())
  }

  @Test
  fun onlyTheEndOfALongLogIsQuoted() {
    proc().alive = false
    Files.createDirectories(log.parent)
    Files.writeString(log, "y".repeat(5_000) + "x".repeat(4_000) + " END")
    assertEquals(
      "llama-server exited with code 0 during startup. Log $log: " +
        "x".repeat(396) + " END",
      refused(),
    )
  }

  @Test
  fun theQuoteIsCappedInLength() {
    proc().alive = false
    Files.createDirectories(log.parent)
    Files.writeString(log, "z".repeat(4_200))
    assertTrue(refused().endsWith(": " + "z".repeat(400)))
  }
}
