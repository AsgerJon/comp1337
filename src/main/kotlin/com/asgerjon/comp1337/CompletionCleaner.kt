package com.asgerjon.comp1337

/**
 * Post-processes raw model output before it becomes ghost text. FIM
 * models routinely regenerate text that already follows the caret, and
 * accepting that duplicates it in the file.
 */
object CompletionCleaner {
  /**
   * Returns the text to show at the caret, or "" for nothing. The result
   * never ends in whitespace.
   */
  fun clean(raw: String, suffix: String): String {
    val text = raw.trimEnd()
    val lineRest = suffix.substringBefore('\n').trim()
    if (lineRest.isEmpty()) return dropRepeatedLines(text, suffix)
    // Caret is mid-line: only complete the current line, and drop
    // whatever repeats the text already to the right of the caret.
    return text.substringBefore('\n').trimEnd()
      .removeSuffix(lineRest).trimEnd()
  }

  /**
   * Removes trailing completion lines that equal the next non-blank
   * lines of the suffix, comparing with indentation ignored. The first
   * completion line is always kept.
   */
  private fun dropRepeatedLines(text: String, suffix: String): String {
    val lines = text.split('\n')
    val next = suffix.split('\n').drop(1)
      .map { it.trim() }.filter { it.isNotEmpty() }
    val maxK = minOf(lines.size - 1, next.size)
    // Ascending, so the last match is the longest. With no match,
    // best stays 0 and the join gives back text, already trimmed.
    var best = 0
    for (k in 1..maxK) {
      if (lines.takeLast(k).map { it.trim() } == next.take(k)) best = k
    }
    return lines.dropLast(best).joinToString("\n").trimEnd()
  }
}
