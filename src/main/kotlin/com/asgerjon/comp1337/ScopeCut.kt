package com.asgerjon.comp1337

/**
 * Keeps a suggestion inside the code construct it was asked for. The
 * IDE parses the document as it would read with the suggestion inserted
 * and reports the spans of the named elements (functions, classes)
 * around the caret; the suggestion is cut where the innermost of those
 * that spans more than one line ends. So a suggestion that finishes the
 * current function and starts the next stops at the boundary, and one
 * that writes a new function stops at that function's end.
 */
object ScopeCut {
  /**
   * Cuts [completion], inserted at [caret] in [text], at the end of the
   * innermost multi-line span in [spans]. Each span is a start and an
   * exclusive end in [text] and must contain [caret]; they nest.
   */
  fun cut(
    completion: String,
    text: String,
    caret: Int,
    spans: List<Pair<Int, Int>>,
  ): String {
    var end = Int.MAX_VALUE
    for ((start, stop) in spans) {
      if (text.indexOf('\n', start) in start until stop) {
        end = minOf(end, stop)
      }
    }
    val keep = end - caret
    if (keep >= completion.length) return completion
    return completion.take(keep).trimEnd()
  }
}
