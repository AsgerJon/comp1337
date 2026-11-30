package com.asgerjon.comp1337

import org.junit.jupiter.api.io.TempDir
import java.net.http.HttpClient
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
    val installer = Installer(dir, Downloader(HttpClient.newHttpClient()))
    val supervisor = ServerSupervisor(
      { argv, _ ->
        launches += argv
        processes.removeFirst()
      },
      { true },
      { 6000 },
      { 0 },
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
    )
  }

  @Test
  fun aMissingInstallOffersTheDownload() {
    val r = runtime()
    val e = assertFailsWith<Comp1337Exception> { r.endpoint(config {}) }
    assertSame(Fix.INSTALL_MANAGED, e.fix)
    assertEquals(
      "Managed mode needs llama-server and Qwen2.5-Coder 1.5B, 1.6 GB " +
        "(default, about 2 GB VRAM): 1 MB to download from github.com " +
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
    assertEquals(
      "http://127.0.0.1:6000",
      r.endpoint(config { useGpu = false }),
    )
    assertEquals(ServerCommand.argv(i, 6000, false), launches.single())
  }

  @Test
  fun installingAgainClearsARememberedStartupFailure() {
    val r = runtime()
    r.install(config {}) { _, _ -> }
    processes += FakeProcess(false, 1)
    assertFailsWith<Comp1337Exception> { r.endpoint(config {}) }
    assertFailsWith<Comp1337Exception> { r.endpoint(config {}) }
    assertEquals(1, launches.size)
    r.install(config {}) { _, _ -> }
    processes += FakeProcess(true, 0)
    r.endpoint(config {})
    assertEquals(2, launches.size)
  }

  @Test
  fun unsupportedSystemsAreRefused() {
    val e = assertFailsWith<Comp1337Exception> {
      runtime(os = "Solaris").endpoint(config {})
    }
    assertTrue(e.reason.startsWith("Managed mode has no llama-server"))
  }
}
