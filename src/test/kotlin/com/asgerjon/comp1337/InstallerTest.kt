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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InstallerTest {
  @TempDir
  lateinit var dir: Path

  private val server = FakeModelServer()
  private val installer by lazy {
    Installer(dir, Downloader(HttpClient.newHttpClient()))
  }

  @AfterTest
  fun stop() {
    server.close()
  }

  private fun build(archive: ByteArray): ServerBuild {
    server.serve("/server.tar.gz", archive)
    return ServerBuild(
      Platform.LINUX_X64,
      Artifact(
        server.url("/server.tar.gz"),
        "server.tar.gz",
        archive.size.toLong(),
        sha256(archive),
      ),
      ArchiveKind.TAR_GZ,
      "llama-b12370/llama-server",
    )
  }

  private val serverArchive = gzip(
    tar(
      tarFile(
        "llama-b12370/llama-server",
        "#!/bin/sh\n".encodeToByteArray(),
        mode = "0000755\u0000",
      ),
    )
  )

  private fun model(name: String, bytes: ByteArray): Artifact {
    server.serve("/$name", bytes)
    return Artifact(
      server.url("/$name"),
      name,
      bytes.size.toLong(),
      sha256(bytes),
    )
  }

  private val modelA by lazy { model("a.gguf", ByteArray(3_000) { 1 }) }
  private val modelB by lazy { model("b.gguf", ByteArray(500) { 2 }) }

  @Test
  fun nothingIsInstalledAtFirst() {
    val b = build(serverArchive)
    assertNull(installer.installed(b, modelA))
    assertEquals(
      b.artifact.size + modelA.size,
      installer.pendingBytes(b, modelA),
    )
    assertEquals(dir.resolve("logs/llama-server.log"), installer.logFile)
  }

  @Test
  fun installFetchesBothWithProgressAndContentAddressedPaths() {
    val b = build(serverArchive)
    val seen = mutableListOf<Pair<Long, Long>>()
    val i = installer.install(b, modelA) { done, total ->
      seen += done to total
    }
    val total = b.artifact.size + modelA.size
    assertTrue(seen.all { it.second == total })
    assertEquals(total, seen.last().first)
    assertTrue(seen.any { it.first == b.artifact.size })
    assertEquals(seen.map { it.first }.sorted(), seen.map { it.first })
    val serverDir = dir.resolve(
      "llama/b12370-${b.artifact.sha256.take(12)}/llama-b12370"
    )
    assertEquals(serverDir.resolve("llama-server"), i.executable)
    assertTrue(Files.isExecutable(i.executable))
    assertEquals(
      dir.resolve("models/${modelA.sha256.take(12)}-a.gguf"),
      i.model,
    )
    assertEquals(3_000, Files.size(i.model))
    assertFalse(Files.exists(dir.resolve("downloads/server.tar.gz")))
    val installed = assertNotNull(installer.installed(b, modelA))
    assertEquals(i.executable, installed.executable)
    assertEquals(i.model, installed.model)
    assertEquals(0, installer.pendingBytes(b, modelA))
  }

  @Test
  fun aCompleteInstallDownloadsNothing() {
    val b = build(serverArchive)
    installer.install(b, modelA) { _, _ -> }
    val before = server.requests.size
    var calls = 0
    installer.install(b, modelA) { _, _ -> calls += 1 }
    assertEquals(before, server.requests.size)
    assertEquals(0, calls)
  }

  @Test
  fun anotherModelOnlyFetchesTheModel() {
    val b = build(serverArchive)
    installer.install(b, modelA) { _, _ -> }
    assertNull(installer.installed(b, modelB))
    assertEquals(modelB.size, installer.pendingBytes(b, modelB))
    server.requests.clear()
    val seen = mutableListOf<Pair<Long, Long>>()
    installer.install(b, modelB) { done, total -> seen += done to total }
    assertEquals(listOf("/b.gguf"), server.requests.map { it.path })
    assertEquals(modelB.size to modelB.size, seen.last())
  }

  @Test
  fun aModelWithoutTheServerIsNotAnInstall() {
    val b = build(serverArchive)
    val path = dir.resolve("models/${modelA.sha256.take(12)}-a.gguf")
    Files.createDirectories(path.parent)
    Files.write(path, ByteArray(3_000) { 1 })
    assertNull(installer.installed(b, modelA))
    assertEquals(b.artifact.size, installer.pendingBytes(b, modelA))
  }

  @Test
  fun aChangedPinIsNotMistakenForTheOldFile() {
    val b = build(serverArchive)
    installer.install(b, modelA) { _, _ -> }
    val other = sha256(ByteArray(3_000) { 7 })
    val repinned = Artifact(modelA.url, modelA.fileName, 3_000, other)
    assertNull(installer.installed(b, repinned))
  }

  @Test
  fun anArchiveWithoutTheServerBinaryIsRefused() {
    val b = build(gzip(tar(tarFile("other", byteArrayOf(1)))))
    val e = assertFailsWith<Comp1337Exception> {
      installer.install(b, modelA) { _, _ -> }
    }
    assertEquals("server.tar.gz has no llama-b12370/llama-server", e.reason)
    assertEquals(listOf("/server.tar.gz"), server.requests.map { it.path })
  }
}
