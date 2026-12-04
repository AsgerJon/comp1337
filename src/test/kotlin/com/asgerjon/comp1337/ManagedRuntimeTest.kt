package com.asgerjon.comp1337

import org.junit.jupiter.api.io.TempDir
import java.net.http.HttpClient
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ManagedRuntimeTest {
  @TempDir
  lateinit var dir: Path

  private val server = FakeModelServer()
  private val launches = mutableListOf<List<String>>()
  private val processes = ArrayDeque<FakeProcess>()
  private val platforms = mutableListOf<Platform>()
  private val models = mutableListOf<ManagedModel>()

  private val archive = gzip(
    tar(
      tarFile(
        "llama-b12370/llama-server",
        byteArrayOf(1),
        mode = "0000755\u0000",
      ),
    )
  )
  private val weights = ByteArray(10) { 3 }
  private var now = 0L

  @AfterTest
  fun stop() {
    server.close()
  }

  private fun runtime(
    os: String = "Linux",
    buildSize: Long = archive.size.toLong(),
    modelSize: Long = weights.size.toLong(),
  ): ManagedRuntime {
    server.serve("/s.tar.gz", archive)
    server.serve("/m.gguf", weights)
    val build = ServerBuild(
      Platform.LINUX_X64,
      Artifact(
        server.url("/s.tar.gz"),
        "s.tar.gz",
        buildSize,
        sha256(archive),
      ),
      ArchiveKind.TAR_GZ,
      "llama-b12370/llama-server",
    )
    val model = Artifact(
      server.url("/m.gguf"),
      "m.gguf",
      modelSize,
      sha256(weights),
    )
    val installer = Installer(
      dir,
      Downloader(HttpClient.newHttpClient(), 4, 1_000, 5_000),
    )
    val supervisor = ServerSupervisor(
      { argv, _, _ ->
        launches += argv
        processes.removeFirst()
      },
      { true },
      { 6000 },
      { "secret" },
      mapOf(),
      { now },
      {},
      installer.logFile,
      1_000,
      StatusBoard(),
    )
    return ManagedRuntime(
      os,
      "amd64",
      {
        platforms += it
        build
      },
      {
        models += it
        model
      },
      installer,
      supervisor,
    ) { now }
  }

  @Test
  fun aMissingInstallOffersTheDownload() {
    val r = runtime()
    val e = assertFailsWith<Comp1337Exception> { r.resolve(config {}) }
    assertSame(Fix.INSTALL_MANAGED, e.fix)
    assertEquals(
      "Managed mode needs llama-server and Qwen2.5-Coder 1.5B, 1.6 GB " +
        "(default, about 3 GB VRAM): 1 MB to download from github.com " +
        "and huggingface.co",
      e.reason,
    )
    assertEquals(listOf(Platform.LINUX_X64), platforms)
    assertEquals(listOf(ManagedModel.QWEN_1_5B), models)
  }

  @Test
  fun pendingMegabytesRoundUp() {
    assertEquals(
      1,
      runtime(buildSize = 999_999, modelSize = 1)
        .pendingMegabytes(config {}),
    )
    assertEquals(
      2,
      runtime(buildSize = 1_000_000, modelSize = 1)
        .pendingMegabytes(config { managedModel = "qwen2.5-coder-7b" }),
    )
    assertEquals(ManagedModel.QWEN_7B, models.last())
  }

  @Test
  fun installThenServeWithTheGpuChoice() {
    val r = runtime()
    val i = r.install(config {}) { _, _ -> }
    assertEquals(0, r.pendingMegabytes(config {}))
    processes += FakeProcess(true, 0)
    now = 1_000
    val c = config {
      useGpu = false
      timeoutMs = 400
    }
    val first = r.resolve(c)
    assertEquals("http://127.0.0.1:6000", first.endpoint)
    assertEquals("secret", first.apiKey)
    assertSame(Backend.LLAMACPP, first.backend)
    assertEquals(1_200, first.timeoutMs)
    assertEquals(
      ServerCommand.argv(i, 6000, false, 32_768),
      launches.single(),
    )
    now = 1_000 + ManagedRuntime.GRACE_MS - 1
    assertEquals(1_200, r.resolve(c).timeoutMs)
    now = 1_000 + ManagedRuntime.GRACE_MS
    assertEquals(400, r.resolve(c).timeoutMs)
    assertEquals(60_000, ManagedRuntime.GRACE_MS)
    assertEquals(3, ManagedRuntime.LENIENCY)
  }

  @Test
  fun installingAgainClearsARememberedStartupFailure() {
    val r = runtime()
    r.install(config {}) { _, _ -> }
    processes += FakeProcess(false, 1)
    assertFailsWith<Comp1337Exception> { r.resolve(config {}) }
    assertFailsWith<Comp1337Exception> { r.resolve(config {}) }
    assertEquals(1, launches.size)
    r.install(config {}) { _, _ -> }
    processes += FakeProcess(true, 0)
    r.resolve(config {})
    assertEquals(2, launches.size)
  }

  @Test
  fun unsupportedSystemsAreRefused() {
    val e = assertFailsWith<Comp1337Exception> {
      runtime(os = "Solaris").resolve(config {})
    }
    assertTrue(e.reason.startsWith("Managed mode has no llama-server"))
  }

  @Test
  fun installingPrunesAndDeletingStopsTheServerFirst() {
    val stale = dir.resolve("models/000000000000-old.gguf")
    Files.createDirectories(stale.parent)
    Files.write(stale, ByteArray(5))
    val r = runtime()
    r.install(config {}) { _, _ -> }
    assertFalse(Files.exists(stale))
    assertEquals(
      listOf(ManagedModel.QWEN_1_5B) + ManagedModel.entries,
      models,
    )
    assertEquals(11, r.downloadedBytes())
    val p = FakeProcess(true, 0)
    processes += p
    r.resolve(config {})
    assertEquals(11, r.deleteDownloads())
    assertEquals(1, p.stops)
    assertEquals(0, r.downloadedBytes())
    val e = assertFailsWith<Comp1337Exception> { r.resolve(config {}) }
    assertSame(Fix.INSTALL_MANAGED, e.fix)
  }
}
