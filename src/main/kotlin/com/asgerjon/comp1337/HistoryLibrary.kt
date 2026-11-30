package com.asgerjon.comp1337

/**
 * The library of accepted suggestions put in front of every prompt, so
 * the model sees how the user writes code. It is built to be cached by
 * llama-server, which reuses whatever start of a prompt is unchanged:
 * - it runs oldest to newest, so a new accept is appended and only that
 *   one file costs processing;
 * - when it outgrows its budget, it is reset to the newest history that
 *   fills [REFILL_PERCENT] of it, so resets (which cost one full
 *   re-read) are rare instead of happening on every accept.
 * Thread-safe.
 */
class HistoryLibrary {
  private var start = 0

  /** The library over [accepted] (oldest first) within [budget] chars. */
  @Synchronized
  fun files(accepted: List<FeedbackEntry>, budget: Int): List<HistoryFile> {
    if (start > accepted.size) start = 0
    if (cost(accepted, start) > budget) {
      // The entries sum to more than the budget, so walking back from the
      // newest always stops on size before running out of entries.
      val floor = budget / 100 * REFILL_PERCENT
      start = accepted.size
      var used = 0
      while (used + text(accepted[start - 1]).length <= floor) {
        start -= 1
        used += text(accepted[start]).length
      }
    }
    val files = mutableListOf<HistoryFile>()
    for (index in start until accepted.size) {
      val entry = accepted[index]
      val name = "kept_${index - start + 1}${ending(entry.file)}"
      files.add(HistoryFile(name, text(entry)))
    }
    return files
  }

  private fun cost(accepted: List<FeedbackEntry>, from: Int): Int {
    var total = 0
    for (index in from until accepted.size) {
      total += text(accepted[index]).length
    }
    return total
  }

  companion object {
    /** Characters of code before and after a suggestion that are shown. */
    const val SHOWN_BEFORE: Int = 300
    const val SHOWN_AFTER: Int = 100

    /** How full a reset leaves the library, in percent of the budget. */
    const val REFILL_PERCENT: Int = 75

    /** An entry as the model sees it: code, the suggestion, code. */
    fun text(entry: FeedbackEntry): String =
      entry.before.takeLast(SHOWN_BEFORE) + entry.suggestion +
        entry.after.take(SHOWN_AFTER)

    /** The extension of [file] with its dot, or "" if it has none. */
    fun ending(file: String): String {
      val extension = file.substringAfterLast('.', "")
      return if (extension.isEmpty()) "" else ".$extension"
    }
  }
}
