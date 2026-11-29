package com.asgerjon.comp1337

/** The text before and after the caret that goes into the prompt. */
class CaretWindow(val prefix: String, val suffix: String) {
  companion object {
    /**
     * Copies only the configured window around [caret] out of [text],
     * never the whole document. Returns null when the offset is stale
     * (outside the text) or there is nothing but whitespace to go on.
     */
    fun around(
      text: CharSequence,
      caret: Int,
      config: CompletionConfig,
    ): CaretWindow? {
      if (caret < 0 || caret > text.length) return null
      val start = maxOf(0, caret - config.prefixChars)
      val end = minOf(text.length, caret + config.suffixChars)
      val prefix = text.subSequence(start, caret).toString()
      val suffix = text.subSequence(caret, end).toString()
      if (prefix.isBlank() && suffix.isBlank()) return null
      return CaretWindow(prefix, suffix)
    }
  }
}
