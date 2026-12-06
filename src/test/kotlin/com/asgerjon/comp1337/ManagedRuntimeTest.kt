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
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ManagedRuntimeTest {
  @TempDir
  lateinit var dir: Path

  private val server = FakeModelServer()
  private val launches = mutableListOf<List<String>>()
  private val processes = ArrayDeque<FakeProcess>()
  private val platforms = mutableListOf<Platform>()
  private val asked = mutableListOf<ManagedModel>()
  private var onAsk: () -> Unit = {}

  private val small = ManagedModel.QWEN_0_5B
  private val usual = ManagedModel.QWEN_1_5B
  private val big = ManagedModel.QWEN_7B

  private val archive = gzip(
    tar(
      tarFile(
        "llama-b12370/llama-server",
        byteArrayOf(1),
        mode = "0000755\u0000",
      ),
    )
  )
  private val archiveSize = archive.size.toLong()
  private var now = 0L

  /** Every model gets its own weights: 10, 11 and 12 bytes. */
  private fun weights(model: ManagedModel): ByteArray =
    ByteArray(10 + model.ordinal) { 3 }

  private fun modelPath(model: ManagedModel): Path = dir.resolve(
    "models/${sha256(weights(model)).take(12)}-${model.id}.gguf"
  )

  @AfterTest
  fun stop() {
    server.close()
  }

  private fun runtime(
    os: String = "Linux",
    pinnedSize: Long? = null,
  ): ManagedRuntime {
    server.serve("/s.tar.gz", archive)
    val build = ServerBuild(
      Platform.LINUX_X64,
      Artifact(
        server.url("/s.tar.gz"),
        "s.tar.gz",
        archiveSize,
        sha256(archive),
      ),
      ArchiveKind.TAR_GZ,
      "llama-b12370/llama-server",
    )
    val artifacts = ManagedModel.entries.associateWith {
      val bytes = weights(it)
      server.serve("/${it.id}.gguf", bytes)
      Artifact(
        server.url("/${it.id}.gguf"),
        "${it.id}.gguf",
        pinnedSize ?: bytes.size.toLong(),
        sha256(bytes),
      )
    }
    val installer = Installer(
      dir,
      Downloader(HttpClient.newHttpClient(), 4, 1_000, 60_000) { 0 },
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
        asked += it
        onAsk()
        artifacts.getValue(it)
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
      "Managed mode needs llama-server and Qwen2.5-Coder 1.5B: " +
        "${archiveSize + 11} bytes to download from github.com and " +
        "huggingface.co",
      e.reason,
    )
    assertEquals(listOf(Platform.LINUX_X64), platforms)
    assertEquals(listOf(usual), asked)
  }

  @Test
  fun pendingBytesCountWhatIsMissing() {
    val r = runtime()
    assertEquals(archiveSize + 12, r.pendingBytes(big))
    assertEquals(big, asked.last())
    r.install(big) { _, _ -> }
    assertEquals(0, r.pendingBytes(big))
    assertEquals(10, r.pendingBytes(small))
  }

  @Test
  fun installThenServeWithTheGpuChoice() {
    val r = runtime()
    val i = r.install(usual) { _, _ -> }
    assertEquals(modelPath(usual), i.model)
    assertEquals(0, r.pendingBytes(usual))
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
    r.install(usual) { _, _ -> }
    processes += FakeProcess(false, 1)
    assertFailsWith<Comp1337Exception> { r.resolve(config {}) }
    assertFailsWith<Comp1337Exception> { r.resolve(config {}) }
    assertEquals(1, launches.size)
    r.install(usual) { _, _ -> }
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
    r.install(usual) { _, _ -> }
    assertFalse(Files.exists(stale))
    assertEquals(listOf(usual) + ManagedModel.entries, asked)
    assertEquals(12, r.downloadedBytes())
    val p = FakeProcess(true, 0)
    processes += p
    r.resolve(config {})
    assertEquals(12, r.deleteDownloads())
    assertEquals(1, p.stops)
    assertEquals(0, r.downloadedBytes())
    val e = assertFailsWith<Comp1337Exception> { r.resolve(config {}) }
    assertSame(Fix.INSTALL_MANAGED, e.fix)
  }

  @Test
  fun aDownloadShowsInTheStatusOfItsModelOnly() {
    val r = runtime()
    val before = r.status(big)
    assertSame(DownloadState.MISSING, before.state)
    assertEquals(modelPath(big), before.path)
    assertEquals(0, before.doneBytes)
    assertEquals(12, before.totalBytes)
    assertNull(r.downloading())
    val reported = mutableListOf<Pair<Long, Long>>()
    val during = mutableListOf<DownloadStatus>()
    val others = mutableListOf<DownloadState>()
    val running = mutableListOf<ManagedModel?>()
    r.install(big) { done, total ->
      reported += done to total
      during += r.status(big)
      others += r.status(small).state
      running += r.downloading()
    }
    assertTrue(during.isNotEmpty())
    for (status in during) {
      assertSame(DownloadState.DOWNLOADING, status.state)
      assertEquals(modelPath(big), status.path)
    }
    assertEquals(reported, during.map { it.doneBytes to it.totalBytes })
    assertEquals(archiveSize + 12 to archiveSize + 12, reported.last())
    assertEquals(setOf(DownloadState.MISSING), others.toSet())
    assertEquals(setOf<ManagedModel?>(big), running.toSet())
    assertNull(r.downloading())
    val after = r.status(big)
    assertSame(DownloadState.INSTALLED, after.state)
    assertEquals(modelPath(big), after.path)
    assertEquals(12, after.doneBytes)
    assertEquals(12, after.totalBytes)
    assertSame(DownloadState.MISSING, r.status(small).state)
  }

  @Test
  fun anInstallCountsAsRunningFromItsStartToItsEnd() {
    val r = runtime()
    r.install(usual) { _, _ -> }
    val seen = mutableListOf<ManagedModel?>()
    onAsk = { seen += r.downloading() }
    r.install(usual) { _, _ -> }
    onAsk = {}
    // Asked once before the install starts, then once per pin to prune.
    assertEquals(
      listOf<ManagedModel?>(null) + ManagedModel.entries.map { usual },
      seen,
    )
    assertNull(r.downloading())
  }

  @Test
  fun aFailedDownloadIsNoLongerShownAsRunning() {
    val r = runtime(pinnedSize = 5)
    assertFailsWith<Comp1337Exception> { r.install(small) { _, _ -> } }
    assertNull(r.downloading())
    assertSame(DownloadState.MISSING, r.status(small).state)
  }

  @Test
  fun theServerBuildHasAStatusToo() {
    val r = runtime()
    val before = r.server()
    assertSame(DownloadState.MISSING, before.state)
    assertEquals(
      dir.resolve("llama/b12370-${sha256(archive).take(12)}"),
      before.path,
    )
    assertEquals(0, before.doneBytes)
    assertEquals(archiveSize, before.totalBytes)
    r.install(small) { _, _ -> }
    val after = r.server()
    assertSame(DownloadState.INSTALLED, after.state)
    assertEquals(before.path, after.path)
    assertEquals(archiveSize, after.doneBytes)
    assertEquals(archiveSize, after.totalBytes)
  }

  @Test
  fun removingAModelStopsTheServerOnlyIfItRunsThatModel() {
    val r = runtime()
    r.install(usual) { _, _ -> }
    r.install(small) { _, _ -> }
    val p = FakeProcess(true, 0)
    processes += p
    r.resolve(config {})
    assertEquals(10, r.remove(small))
    assertEquals(0, p.stops)
    assertSame(DownloadState.MISSING, r.status(small).state)
    assertSame(DownloadState.INSTALLED, r.status(usual).state)
    assertEquals(11, r.remove(usual))
    assertEquals(1, p.stops)
    assertSame(DownloadState.MISSING, r.status(usual).state)
    assertSame(DownloadState.INSTALLED, r.server().state)
    assertEquals(0, r.remove(usual))
    val e = assertFailsWith<Comp1337Exception> { r.resolve(config {}) }
    assertSame(Fix.INSTALL_MANAGED, e.fix)
  }
}
