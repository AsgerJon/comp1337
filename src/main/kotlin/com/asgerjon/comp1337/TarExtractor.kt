package com.asgerjon.comp1337

import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * A deliberately small tar reader for the pinned llama.cpp archives:
 * GNU or POSIX ustar headers with regular files, directories and
 * symlinks. Anything else (hard links, PAX headers, sparse files,
 * truncation) raises instead of being skipped.
 */
object TarExtractor {
  private const val BLOCK = 512
  private const val GNU_MAGIC = "ustar  "
  private const val POSIX_MAGIC = "ustar"
  private const val EXECUTE_BITS = 0b001_001_001L

  /** Extracts the uncompressed tar [input] into the directory [root]. */
  fun extract(input: InputStream, root: Path) {
    val header = ByteArray(BLOCK)
    while (true) {
      readFully(input, header, BLOCK)
      if (isZero(header)) return
      val name = entryName(header)
      val size = octal(header, 124, 12, name)
      when (val type = header[156].toInt()) {
        '0'.code, 0 -> file(input, root, name, size, header)
        '5'.code -> Files.createDirectories(SafePath.entry(root, name))
        '2'.code -> symlink(root, name, text(header, 157, 100))
        else -> throw Comp1337Exception(
          "Unsupported tar entry type '${type.toChar()}' for $name"
        )
      }
    }
  }

  private fun file(
    input: InputStream,
    root: Path,
    name: String,
    size: Long,
    header: ByteArray,
  ) {
    val target = SafePath.entry(root, name)
    Files.createDirectories(target.parent)
    // The pinned archives hold nothing near 2 GB; toIntExact raises if
    // a header ever claims otherwise.
    val data = ByteArray(Math.toIntExact(size))
    readFully(input, data, data.size)
    Files.write(target, data)
    val padding = ((BLOCK - size % BLOCK) % BLOCK).toInt()
    readFully(input, ByteArray(BLOCK), padding)
    val mode = octal(header, 100, 8, name)
    if ((mode and EXECUTE_BITS) != 0L) {
      target.toFile().setExecutable(true, false)
    }
  }

  private fun symlink(root: Path, name: String, target: String) {
    val link = SafePath.entry(root, name)
    Files.createDirectories(link.parent)
    Files.createSymbolicLink(link, SafePath.linkTarget(root, link, target))
  }

  private fun entryName(header: ByteArray): String {
    val name = text(header, 0, 100)
    val magic = text(header, 257, 8)
    if (magic == GNU_MAGIC) return name
    if (magic != POSIX_MAGIC) {
      throw Comp1337Exception("Not a ustar archive (magic '$magic')")
    }
    val prefix = text(header, 345, 155)
    return if (prefix.isEmpty()) name else "$prefix/$name"
  }

  private fun readFully(input: InputStream, into: ByteArray, count: Int) {
    if (input.readNBytes(into, 0, count) != count) {
      throw Comp1337Exception("Tar archive is truncated")
    }
  }

  private fun isZero(block: ByteArray): Boolean {
    for (b in block) {
      if (b.toInt() != 0) return false
    }
    return true
  }

  private fun text(header: ByteArray, offset: Int, length: Int): String {
    var end = offset
    while (end < offset + length && header[end].toInt() != 0) end += 1
    return String(header, offset, end - offset, StandardCharsets.UTF_8)
  }

  /** Parses a NUL- or space-terminated octal field; nothing else. */
  private fun octal(
    header: ByteArray,
    offset: Int,
    length: Int,
    name: String,
  ): Long {
    var value = 0L
    var any = false
    var i = offset
    while (i < offset + length) {
      val b = header[i].toInt()
      if (b == 0 || b == ' '.code) break
      val digit = b - '0'.code
      if (digit !in 0..7) {
        throw Comp1337Exception("Bad octal field in tar header for $name")
      }
      value = value * 8 + digit
      any = true
      i += 1
    }
    if (!any) {
      throw Comp1337Exception("Empty octal field in tar header for $name")
    }
    return value
  }
}
