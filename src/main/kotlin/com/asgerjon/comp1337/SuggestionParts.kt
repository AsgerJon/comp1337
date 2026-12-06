package com.asgerjon.comp1337

/**
 * Where a suggestion is cut when it is accepted a piece at a time in
 * the Try it field of the settings. It follows what the IDE does in a
 * real editor, where the IDE itself does the cutting.
 */
object SuggestionParts {
  /**
   * How many characters of [text] its next word takes: the blanks in
   * front of the word and the word, or else those blanks alone, or else
   * one character. A line end is a piece of its own.
   */
  fun word(text: String): Int {
    var start = 0
    while (start < text.length && blank(text[start])) start += 1
    var end = start
    while (end < text.length && wordy(text[end])) end += 1
    if (end > start) return end
    if (start > 0) return start
    return minOf(1, text.length)
  }

  /**
   * How many characters of [text] the rest of its first line takes, the
   * line end included.
   */
  fun line(text: String): Int {
    val end = text.indexOf('\n')
    if (end < 0) return text.length
    return end + 1
  }

  private fun blank(c: Char): Boolean = c == ' ' || c == '\t'

  private fun wordy(c: Char): Boolean = c.isLetterOrDigit() || c == '_'
}
