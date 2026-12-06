package com.asgerjon.comp1337

/**
 * Byte counts as people read them, in the decimal units that download
 * sites use.
 */
object ByteSize {
  private const val KB = 1_000L
  private const val MB = 1_000_000L
  private const val GB = 1_000_000_000L

  /** [bytes] as "512 bytes", "37 kB", "1.3 MB", "531 MB" or "1.6 GB". */
  fun text(bytes: Long): String {
    if (bytes < KB) return "$bytes bytes"
    if (bytes < MB) return scaled(bytes, KB) + " kB"
    if (bytes < GB) return scaled(bytes, MB) + " MB"
    return scaled(bytes, GB) + " GB"
  }

  /** How far a download is, in whole megabytes: "312 of 1646 MB". */
  fun progress(done: Long, total: Long): String =
    "${done / MB} of ${total / MB} MB"

  /**
   * [bytes] in [unit]s: one decimal below ten, none from ten up. The
   * whole units and the rest are rounded apart, so no size is too big.
   */
  private fun scaled(bytes: Long, unit: Long): String {
    val whole = bytes / unit
    val rest = bytes % unit
    val tenths = whole * 10 + (rest * 10 + unit / 2) / unit
    if (tenths < 100) return "${tenths / 10}.${tenths % 10}"
    return (whole + (rest + unit / 2) / unit).toString()
  }
}
