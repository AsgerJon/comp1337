package com.asgerjon.comp1337

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Lowercase hex SHA-256 of [bytes]. */
fun sha256(bytes: ByteArray): String =
  HexFormat.of()
    .formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

/** One hand-built 512-byte tar header. */
fun tarHeader(
  name: String,
  type: Char,
  size: Long = 0,
  mode: String = "0000644\u0000",
  link: String = "",
  magic: TarMagic = TarMagic.GNU,
  prefix: String = "",
  sizeField: String = String.format("%011o", size) + "\u0000",
): ByteArray {
  val h = ByteArray(512)
  fun put(offset: Int, text: String) {
    val bytes = text.encodeToByteArray()
    bytes.copyInto(h, offset)
  }
  put(0, name)
  put(100, mode)
  put(108, "0000000\u0000")
  put(116, "0000000\u0000")
  put(124, sizeField)
  put(136, "00000000000\u0000")
  put(148, "        ")
  h[156] = type.code.toByte()
  put(157, link)
  when (magic) {
    TarMagic.GNU -> put(257, "ustar  \u0000")
    TarMagic.POSIX -> put(257, "ustar\u000000")
    TarMagic.OTHER -> put(257, "notar\u000000")
  }
  put(345, prefix)
  return h
}

/** A regular file entry: header, data, and padding to 512 bytes. */
fun tarFile(
  name: String,
  data: ByteArray,
  mode: String = "0000644\u0000",
  magic: TarMagic = TarMagic.GNU,
  prefix: String = "",
): ByteArray {
  val out = ByteArrayOutputStream()
  val size = data.size.toLong()
  out.write(tarHeader(name, '0', size, mode, "", magic, prefix))
  out.write(data)
  out.write(ByteArray((512 - data.size % 512) % 512))
  return out.toByteArray()
}

/** Concatenates [parts] and appends the two zero end blocks. */
fun tar(vararg parts: ByteArray): ByteArray {
  val out = ByteArrayOutputStream()
  parts.forEach { out.write(it) }
  out.write(ByteArray(1024))
  return out.toByteArray()
}

/** Gzips [bytes]. */
fun gzip(bytes: ByteArray): ByteArray {
  val out = ByteArrayOutputStream()
  GZIPOutputStream(out).use { it.write(bytes) }
  return out.toByteArray()
}

/** A zip of [entries]; names ending in '/' become directories. */
fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
  val out = ByteArrayOutputStream()
  ZipOutputStream(out).use { z ->
    for ((name, data) in entries) {
      z.putNextEntry(ZipEntry(name))
      z.write(data)
      z.closeEntry()
    }
  }
  return out.toByteArray()
}
