package com.asgerjon.comp1337

import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.net.http.HttpClient
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DownloaderTest {
  @TempDir
  lateinit var dir: Path

  private val server = FakeModelServer()
  private val downloader = Downloader(
    HttpClient.newBuilder()
      .followRedirects(HttpClient.Redirect.NORMAL)
      .build()
  )
  private val bytes = ByteArray(200_000) { (it % 251).toByte() }

  @AfterTest
  fun stop() {
    server.close()
  }

  private fun artifact(
    path: String = "/a.bin",
    size: Long = bytes.size.toLong(),
    sha: String = sha256(bytes),
  ) = Artifact(server.url(path), "a.bin", size, sha)

  private fun dest(): Path = dir.resolve("sub").resolve("a.bin")

  private fun partial(): Path = dir.resolve("sub").resolve("a.bin.partial")

  @Test
  fun downloadsVerifiesAndReportsProgress() {
    server.serve("/a.bin", bytes)
    val seen = mutableListOf<Long>()
    downloader.download(artifact(), dest()) { seen += it }
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    assertFalse(Files.exists(partial()))
    assertTrue(seen.size > 1, "progress calls: $seen")
    assertEquals(bytes.size.toLong(), seen.last())
    assertEquals(seen.sorted().distinct(), seen)
  }

  @Test
  fun followsRedirects() {
    server.serve("/a.bin", bytes)
    server.routes["/r"] = FakeModelServer.Reply(
      302,
      ByteArray(0),
      mapOf("Location" to server.url("/a.bin")),
      -1,
    )
    downloader.download(artifact("/r"), dest()) {}
    assertContentEquals(bytes, Files.readAllBytes(dest()))
  }

  @Test
  fun replacesAnExistingFile() {
    Files.createDirectories(dest().parent)
    Files.writeString(dest(), "old")
    server.serve("/a.bin", bytes)
    downloader.download(artifact(), dest()) {}
    assertContentEquals(bytes, Files.readAllBytes(dest()))
  }

  private fun refused(a: Artifact): Comp1337Exception {
    Files.createDirectories(dest().parent)
    Files.writeString(dest(), "old")
    val e = assertFailsWith<Comp1337Exception> {
      downloader.download(a, dest()) {}
    }
    assertEquals("old", Files.readString(dest()))
    assertFalse(Files.exists(partial()))
    return e
  }

  @Test
  fun checksumMismatchIsRefused() {
    server.serve("/a.bin", bytes)
    val wrong = sha256(byteArrayOf(1))
    val e = refused(artifact(sha = wrong))
    assertEquals(
      "Checksum mismatch for a.bin: expected $wrong, got ${sha256(bytes)}",
      e.reason,
    )
  }

  @Test
  fun shorterThanPinnedIsRefused() {
    server.serve("/a.bin", bytes)
    val e = refused(artifact(size = 200_001))
    assertEquals(
      "Download of a.bin is 200000 bytes; the pin says 200001",
      e.reason,
    )
  }

  @Test
  fun longerThanPinnedIsRefused() {
    server.serve("/a.bin", bytes)
    val e = refused(artifact(size = 199_999))
    assertEquals(
      "Download of a.bin is larger than the pinned 199999 bytes",
      e.reason,
    )
  }

  @Test
  fun httpErrorsAreRefused() {
    server.routes["/a.bin"] =
      FakeModelServer.Reply(404, "nope".encodeToByteArray(), emptyMap(), -1)
    val e = refused(artifact())
    assertEquals("Download of a.bin failed: HTTP 404", e.reason)
  }

  @Test
  fun brokenConnectionIsRefused() {
    server.routes["/a.bin"] = FakeModelServer.Reply(
      200,
      bytes.copyOf(70_000),
      emptyMap(),
      bytes.size.toLong(),
    )
    val e = refused(artifact())
    assertTrue(
      e.reason.startsWith("Download of a.bin broke off: "),
      e.reason,
    )
    assertIs<IOException>(e.cause)
  }

  @Test
  fun unreachableServerIsRefused() {
    val a = artifact()
    server.close()
    val e = refused(a)
    assertTrue(e.reason.startsWith("Cannot download a.bin: "), e.reason)
    assertIs<IOException>(e.cause)
  }

  @Test
  fun progressCanAbortTheDownload() {
    server.serve("/a.bin", bytes)
    val cancel = IllegalStateException("cancelled")
    val e = assertFailsWith<IllegalStateException> {
      downloader.download(artifact(), dest()) { throw cancel }
    }
    assertSame(cancel, e)
    assertFalse(Files.exists(dest()))
    assertFalse(Files.exists(partial()))
  }
}
