package com.asgerjon.comp1337

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** How the settings page words the history. */
object HistoryView {
  private val FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

  /**
   * [time], recorded as an ISO instant, as a date and time in [zone].
   * Anything else (an imported entry may carry any text) is returned
   * as it is.
   */
  fun time(time: String, zone: ZoneId): String {
    val instant = try {
      Instant.parse(time)
    } catch (e: DateTimeParseException) {
      return time
    }
    return FORMAT.format(instant.atZone(zone))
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

  /** How much history there is, in one line. */
  fun stats(kept: Int, undone: Int, bytes: Long): String =
    "$kept kept, $undone undone, ${ByteSize.text(bytes)} on disk"
}
