package com.asgerjon.comp1337

/**
 * What the history keeps of the text that accepting a suggestion put
 * into a file. An entry never crosses a line end: however much was
 * accepted at once, the entry is one line. So entries stay small and
 * alike, and a change further down does not spoil them.
 */
object EntryCut {
  /**
   * How many characters of [inserted] become the entry: everything up
   * to the end of its first line that holds more than blanks, without
   * that line end. A suggestion often starts with a line end, so a
   * blank start is part of the entry. 0 if [inserted] is all blanks.
   */
  fun length(inserted: CharSequence): Int {
    val first = inserted.indexOfFirst { !it.isWhitespace() }
    if (first < 0) return 0
    val end = inserted.indexOf('\n', first)
    if (end == -1) return inserted.length
    return end
  }

  /**
   * Whether [piece], inserted right behind an entry, goes on with the
   * line of that entry and so belongs to it. A piece that starts with
   * a line end does not: the line of the entry is over.
   */
  fun goesOn(piece: CharSequence): Boolean =
    piece.isNotEmpty() && piece[0] != '\n'
}
