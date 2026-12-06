package com.asgerjon.comp1337

import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** How the settings page words the history. */
object HistoryView {
  private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

  /**
   * [time], recorded as an ISO instant, as a date and time in [zone].
   * Anything else is returned as it is: an imported entry may carry any
   * text there, or an instant too far off to be a date in [zone].
   */
  fun time(time: String, zone: ZoneId): String = try {
    FORMAT.format(Instant.parse(time).atZone(zone))
  } catch (e: DateTimeException) {
    time
  }

  /** The first line of [suggestion] and how many more lines follow. */
  fun summary(suggestion: String): String {
    val lines = suggestion.trim().lines()
    val first = lines[0].trim()
    val more = lines.size - 1
    if (more == 0) return first
    if (more == 1) return "$first (+1 line)"
    return "$first (+$more lines)"
  }

  /** How many records the history holds, in one line. */
  fun stats(kept: Int, undone: Int, bytes: Long): String =
    "Records: $kept kept, $undone undone, " +
      "${ByteSize.text(bytes)} on disk"
}
