package com.asgerjon.comp1337

import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OsProcessTest {
  @TempDir
  lateinit var dir: Path

  @BeforeTest
  fun posixOnly() {
    assumeFalse(System.getProperty("os.name").startsWith("Windows"))
  }

  private fun log(): Path = dir.resolve("logs/server.log")

  private val path = mapOf("PATH" to System.getenv("PATH"))

  /** Waits until the log shows [words], however long that takes. */
  private fun awaitLog(vararg words: String) {
    while (true) {
      val text = if (Files.exists(log())) Files.readString(log()) else ""
      if (words.all { text.contains(it) }) return
      Thread.sleep(10)
    }
  }

  @Test
  fun aPoliteProcessStopsOnRequestAndLogsBothStreams() {
    // A minute of grace: a process that stops when asked never
    // comes near it, however slow the machine.
    val p = OsProcessLauncher(60_000).start(
      listOf("sh", "-c", "echo out; echo err 1>&2; exec sleep 300"),
      path,
      log(),
    )
    awaitLog("out", "err")
    assertTrue(p.isAlive)
    assertTrue(p.stop())
    assertFalse(p.isAlive)
    assertEquals(143, p.exitCode())
  }

  @Test
  fun aStubbornProcessIsKilledAfterTheGracePeriod() {
    val p = OsProcessLauncher(200).start(
      listOf(
        "sh",
        "-c",
        "trap '' TERM; echo ready; while :; do sleep 0.05; done",
      ),
      path,
      log(),
    )
    awaitLog("ready")
    val started = System.nanoTime()
    assertFalse(p.stop())
    val elapsedMs = (System.nanoTime() - started) / 1_000_000
    assertFalse(p.isAlive)
    assertEquals(137, p.exitCode())
    assertTrue(elapsedMs >= 200, "killed after $elapsedMs ms")
  }

  @Test
  fun anInterruptedStopKillsAtOnce() {
    val p = OsProcessLauncher(60_000).start(
      listOf(
        "sh",
        "-c",
        "trap '' TERM; echo ready; while :; do sleep 0.05; done",
      ),
      path,
      log(),
    )
    awaitLog("ready")
    // The process ignores the polite request, and the minute of grace
    // is cut short by the interrupt: nobody else would kill it.
    Thread.currentThread().interrupt()
    assertFailsWith<InterruptedException> { p.stop() }
    while (p.isAlive) Thread.sleep(10)
    assertEquals(137, p.exitCode())
  }

  @Test
  fun aMissingBinaryIsReported() {
    val e = assertFailsWith<Comp1337Exception> {
      OsProcessLauncher(100).start(
        listOf("/nonexistent/ls"),
        path,
        log(),
      )
    }
    assertTrue(
      e.reason.startsWith("Cannot start /nonexistent/ls: java.io."),
      e.reason,
    )
  }

  @Test
  fun theProcessSeesExactlyTheGivenEnvironment() {
    assertTrue(System.getenv().containsKey("HOME"))
    val p = OsProcessLauncher(1_000).start(
      listOf("sh", "-c", "echo \"k=${'$'}K home=${'$'}{HOME-unset}\""),
      path + ("K" to "v"),
      log(),
    )
    awaitLog("k=v home=unset")
    p.stop()
  }
}
