package com.asgerjon.comp1337

import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TarExtractorTest {
  @TempDir
  lateinit var dir: Path

  private fun extract(bytes: ByteArray) =
    TarExtractor.extract(ByteArrayInputStream(bytes), dir)

  private fun refused(bytes: ByteArray): String =
    assertFailsWith<Comp1337Exception> { extract(bytes) }.reason

  private fun text(rel: String): String = Files.readString(dir.resolve(rel))

  @Test
  fun extractsFilesDirectoriesAndSymlinks() {
    extract(
      tar(
        tarHeader("pkg/", '5'),
        tarFile("pkg/a.txt", "hello".encodeToByteArray()),
        tarHeader("pkg/link", '2', link = "a.txt"),
        tarHeader("pkg/deep/link2", '2', link = "../a.txt"),
      )
    )
    assertTrue(Files.isDirectory(dir.resolve("pkg")))
    assertEquals("hello", text("pkg/a.txt"))
    val link = dir.resolve("pkg/link")
    assertTrue(Files.isSymbolicLink(link))
    assertEquals(Path.of("a.txt"), Files.readSymbolicLink(link))
    assertEquals("hello", text("pkg/link"))
    assertEquals("hello", text("pkg/deep/link2"))
  }

  @Test
  fun executeBitsAreHonoured() {
    // Windows has no execute bit (every file reads as executable), and
    // tarballs are only unpacked for Linux and macOS.
    assumeFalse(System.getProperty("os.name").startsWith("Windows"))
    extract(
      tar(
        tarFile("run", byteArrayOf(1), mode = "0000755\u0000"),
        tarFile("owner", byteArrayOf(1), mode = "0000100\u0000"),
        tarFile("plain", byteArrayOf(1), mode = "0000644\u0000"),
      )
    )
    assertTrue(Files.isExecutable(dir.resolve("run")))
    assertTrue(Files.isExecutable(dir.resolve("owner")))
    assertFalse(Files.isExecutable(dir.resolve("plain")))
  }

  @Test
  fun everyPaddingCaseKeepsTheStreamAligned() {
    val sizes = listOf(0, 1, 511, 512, 513, 1500)
    val parts = sizes.map { n ->
      tarFile("f$n", ByteArray(n) { (it % 7).toByte() })
    }
    extract(tar(*parts.toTypedArray(), tarFile("last", byteArrayOf(9))))
    for (n in sizes) {
      val expected = ByteArray(n) { (it % 7).toByte() }
      assertContentEquals(expected, Files.readAllBytes(dir.resolve("f$n")))
    }
    val last = Files.readAllBytes(dir.resolve("last"))
    assertContentEquals(byteArrayOf(9), last)
  }

  @Test
  fun nulTypeIsARegularFile() {
    // Not named "nul": that is the null device on Windows.
    val h = tarHeader("untyped", '\u0000', 2)
    extract(tar(h, "hi".encodeToByteArray(), ByteArray(510)))
    assertEquals("hi", text("untyped"))
  }

  @Test
  fun posixHeadersUseThePrefixField() {
    extract(
      tar(
        tarFile("a.txt", "p".encodeToByteArray(), magic = TarMagic.POSIX,
          prefix = "deep/dir"),
        tarFile("b.txt", "q".encodeToByteArray(), magic = TarMagic.POSIX),
      )
    )
    assertEquals("p", text("deep/dir/a.txt"))
    assertEquals("q", text("b.txt"))
  }

  @Test
  fun gnuHeadersIgnoreThePrefixRegion() {
    extract(tar(tarFile("g.txt", "g".encodeToByteArray(), prefix = "zzz")))
    assertEquals("g", text("g.txt"))
  }

  @Test
  fun spaceTerminatedAndFullWidthOctalFieldsParse() {
    val spaced = tarHeader(
      "s",
      '0',
      mode = "000755 \u0000",
      sizeField = "00000000005 ",
    )
    val full = tarHeader("w", '0', sizeField = "000000000012")
    val seven = tarHeader("v", '0', sizeField = "00000000017\u0000")
    extract(
      tar(
        spaced, "12345".encodeToByteArray(), ByteArray(507),
        full, ByteArray(10) { 1 }, ByteArray(502),
        seven, ByteArray(15) { 2 }, ByteArray(497),
      )
    )
    assertEquals("12345", text("s"))
    assertTrue(Files.isExecutable(dir.resolve("s")))
    assertEquals(10, Files.size(dir.resolve("w")))
    assertEquals(15, Files.size(dir.resolve("v")))
  }

  @Test
  fun aHundredCharacterNameIsReadExactly() {
    val name = "n".repeat(100)
    extract(tar(tarFile(name, byteArrayOf(5))))
    assertTrue(Files.exists(dir.resolve(name)))
  }

  @Test
  fun readingStopsAtTheFirstZeroBlock() {
    val bytes = tar(tarFile("one", byteArrayOf(1))) +
      tarFile("two", byteArrayOf(2))
    extract(bytes)
    assertTrue(Files.exists(dir.resolve("one")))
    assertFalse(Files.exists(dir.resolve("two")))
  }

  @Test
  fun foreignMagicIsRefused() {
    val h = tarHeader("x", '0', magic = TarMagic.OTHER)
    assertEquals("Not a ustar archive (magic 'notar')", refused(tar(h)))
  }

  @Test
  fun unsupportedEntryTypesAreRefused() {
    assertEquals(
      "Unsupported tar entry type '1' for hard",
      refused(tar(tarHeader("hard", '1', link = "x"))),
    )
  }

  @Test
  fun truncationIsRefusedEverywhere() {
    val header = tarHeader("t", '0', 1000)
    val truncated = "Tar archive is truncated"
    assertEquals(truncated, refused(ByteArray(0)))
    assertEquals(truncated, refused(ByteArray(100)))
    assertEquals(truncated, refused(header + ByteArray(600)))
    val small = tarHeader("t", '0', 10)
    assertEquals(truncated, refused(small + ByteArray(10)))
  }

  @Test
  fun badOctalDigitsAreRefused() {
    val fields = listOf(
      "00000000008\u0000",
      "00000000009\u0000",
      "0000000000/\u0000",
    )
    for (field in fields) {
      assertEquals(
        "Bad octal field in tar header for b",
        refused(tar(tarHeader("b", '0', sizeField = field))),
      )
    }
  }

  @Test
  fun emptyOctalFieldsAreRefused() {
    for (field in listOf("\u0000".repeat(12), " 0000000000\u0000")) {
      assertEquals(
        "Empty octal field in tar header for e",
        refused(tar(tarHeader("e", '0', sizeField = field))),
      )
    }
  }

  @Test
  fun escapingEntriesAndLinksAreRefused() {
    assertEquals(
      "Archive entry '../evil' escapes $dir",
      refused(tar(tarFile("../evil", byteArrayOf(1)))),
    )
    assertEquals(
      "Archive symlink l -> '../../x' escapes $dir",
      refused(tar(tarHeader("d/l", '2', link = "../../x"))),
    )
    assertEquals(
      "Archive entry '../d' escapes $dir",
      refused(tar(tarHeader("../d", '5'))),
    )
  }
}
