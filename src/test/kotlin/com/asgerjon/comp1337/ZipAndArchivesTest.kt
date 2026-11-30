package com.asgerjon.comp1337

import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ZipAndArchivesTest {
  @TempDir
  lateinit var dir: Path

  @Test
  fun zipEntriesAndDirectoriesAreExtracted() {
    val root = dir.resolve("z")
    ZipExtractor.extract(
      ByteArrayInputStream(
        zip(
          "bin/" to ByteArray(0),
          "bin/a.exe" to "exe".encodeToByteArray(),
          "nested/deep/b.dll" to "dll".encodeToByteArray(),
          "top.txt" to "top".encodeToByteArray(),
        )
      ),
      root,
    )
    assertTrue(Files.isDirectory(root.resolve("bin")))
    assertEquals("exe", Files.readString(root.resolve("bin/a.exe")))
    assertEquals("dll", Files.readString(root.resolve("nested/deep/b.dll")))
    assertEquals("top", Files.readString(root.resolve("top.txt")))
  }

  @Test
  fun escapingZipEntriesAreRefused() {
    val root = dir.resolve("z")
    val e = assertFailsWith<Comp1337Exception> {
      ZipExtractor.extract(
        ByteArrayInputStream(zip("../x" to byteArrayOf(1))),
        root,
      )
    }
    assertEquals("Archive entry '../x' escapes $root", e.reason)
  }

  private fun archive(name: String, bytes: ByteArray): Path {
    val path = dir.resolve(name)
    Files.write(path, bytes)
    return path
  }

  private fun dest(): Path = dir.resolve("out")

  private fun partial(): Path = dir.resolve("out.partial")

  @Test
  fun unpacksTarGzIntoTheDestination() {
    val a = archive(
      "a.tar.gz",
      gzip(tar(tarFile("p/x", "x".encodeToByteArray()))),
    )
    Archives.unpack(a, ArchiveKind.TAR_GZ, dest())
    assertEquals("x", Files.readString(dest().resolve("p/x")))
    assertFalse(Files.exists(partial()))
  }

  @Test
  fun unpacksZipReplacingTheOldDestinationAndStalePartial() {
    Files.createDirectories(dest())
    Files.writeString(dest().resolve("old"), "old")
    Files.createDirectories(partial())
    Files.writeString(partial().resolve("stale"), "stale")
    val a = archive("a.zip", zip("new" to "new".encodeToByteArray()))
    Archives.unpack(a, ArchiveKind.ZIP, dest())
    assertEquals("new", Files.readString(dest().resolve("new")))
    assertFalse(Files.exists(dest().resolve("old")))
    assertFalse(Files.exists(dest().resolve("stale")))
    assertFalse(Files.exists(partial()))
  }

  private fun keepsOldDestination(block: () -> Unit): Comp1337Exception {
    Files.createDirectories(dest())
    Files.writeString(dest().resolve("old"), "old")
    val e = assertFailsWith<Comp1337Exception> { block() }
    assertEquals("old", Files.readString(dest().resolve("old")))
    assertFalse(Files.exists(partial()))
    return e
  }

  @Test
  fun corruptArchivesAreRefusedAndChangeNothing() {
    val a = archive("bad.tar.gz", byteArrayOf(1, 2, 3, 4))
    val e = keepsOldDestination {
      Archives.unpack(a, ArchiveKind.TAR_GZ, dest())
    }
    assertTrue(
      e.reason.startsWith("Cannot unpack bad.tar.gz: java.util.zip."),
      e.reason,
    )
  }

  @Test
  fun extractorRefusalsPropagateAndChangeNothing() {
    val a = archive("evil.zip", zip("../x" to byteArrayOf(1)))
    val e = keepsOldDestination {
      Archives.unpack(a, ArchiveKind.ZIP, dest())
    }
    assertEquals("Archive entry '../x' escapes ${partial()}", e.reason)
  }

  @Test
  fun deleteTreeRemovesLinksButNotWhatTheyPointAt() {
    val outside = dir.resolve("outside")
    Files.createDirectories(outside)
    Files.writeString(outside.resolve("keep"), "keep")
    val tree = dir.resolve("tree")
    Files.createDirectories(tree.resolve("sub"))
    Files.createSymbolicLink(tree.resolve("sub/link"), outside)
    Archives.deleteTree(tree)
    assertFalse(Files.exists(tree))
    assertEquals("keep", Files.readString(outside.resolve("keep")))
    Archives.deleteTree(tree)
  }
}
