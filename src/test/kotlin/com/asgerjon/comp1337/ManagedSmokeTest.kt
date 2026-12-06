package com.asgerjon.comp1337

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.api.io.TempDir
import java.net.http.HttpClient
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * End to end against the real pinned artifacts: downloads llama-server
 * and the 0.5B model, starts the server and asks it for a completion.
 * Needs network and about 600 MB, so it only runs with COMP1337_SMOKE=1.
 */
@EnabledIfEnvironmentVariable(named = "COMP1337_SMOKE", matches = "1")
class ManagedSmokeTest {
  @TempDir
  lateinit var dir: Path

  @Test
  fun downloadsStartsAndCompletes() {
    val installer = Installer(
      dir,
      Downloader(
        HttpClient.newBuilder()
          .followRedirects(HttpClient.Redirect.NORMAL)
          .build(),
        8,
        16L shl 20,
        15_000,
      ) { System.currentTimeMillis() },
    )
    val supervisor = ServerSupervisor(
      OsProcessLauncher(5_000),
      HttpHealthProbe(HttpClient.newHttpClient(), 1_000),
      LoopbackPorts,
      SecureKeys,
      System.getenv(),
      { System.currentTimeMillis() },
      { Thread.sleep(it) },
      installer.logFile,
      180_000,
      StatusBoard(),
    )
    val runtime = ManagedRuntime(
      System.getProperty("os.name"),
      System.getProperty("os.arch"),
      ServerBuild::of,
      ManagedModel::artifact,
      installer,
      supervisor,
    ) { System.currentTimeMillis() }
    val c = config {
      managedModel = "qwen2.5-coder-0.5b"
      timeoutMs = 10_000
    }
    runtime.install(c.managedModel) { _, _ -> }
    try {
      val backend = RoutingBackend(ModelClient(30_000), runtime) { it }
      val warm = Prompt("def f(", "):\n  pass\n", listOf())
      assertTrue(backend.warmupOnce(warm, c))
      val history = listOf(
        HistoryFile("kept_1.py", "def mul(a, b):\n    return a * b\n"),
      )
      val prompt = Prompt("def add(a, b):\n    return ", "\n", history)
      val raw = backend.complete(prompt, c)
      val text = CompletionCleaner.clean(assertNotNull(raw).text, "\n")
      assertEquals("a + b", text)
      val keyless = runtime.resolve(c).copy(apiKey = "")
      val refused = assertFailsWith<Comp1337Exception> {
        ModelClient(30_000).complete(prompt, keyless)
      }
      assertTrue(refused.reason.startsWith("HTTP 401 "), refused.reason)
    } finally {
      supervisor.stop()
    }
  }
}
