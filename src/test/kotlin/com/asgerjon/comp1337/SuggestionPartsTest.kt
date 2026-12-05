package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals

class SuggestionPartsTest {
  /** [text] as the pieces that accepting word by word takes. */
  private fun words(text: String): List<String> {
    val pieces = mutableListOf<String>()
    var rest = text
    while (rest.isNotEmpty()) {
      val taken = SuggestionParts.word(rest)
      pieces += rest.take(taken)
      rest = rest.drop(taken)
    }
    return pieces
  }

  @Test
  fun wordsComeWithTheBlanksInFrontOfThem() {
    assertEquals(
      listOf("alpha", " beta", " gamma", "\n", "second", " line"),
      words("alpha beta gamma\nsecond line"),
    )
    assertEquals(listOf("\t x1_y", " été"), words("\t x1_y été"))
  }

  @Test
  fun blanksWithoutAWordAreAPieceOfTheirOwn() {
    assertEquals(listOf("x", "  ", "\n", "y"), words("x  \ny"))
    assertEquals(listOf("  "), words("  "))
    assertEquals(listOf(" ", "(", "a"), words(" (a"))
  }

  @Test
  fun anythingElseGoesOneCharacterAtATime() {
    assertEquals(
      listOf("foo", "(", "bar", ",", " baz", ")", ":"),
      words("foo(bar, baz):"),
    )
    assertEquals(listOf("\n", "\n", "a"), words("\n\na"))
  }

  @Test
  fun nothingHasNoWord() {
    assertEquals(0, SuggestionParts.word(""))
  }

  @Test
  fun aLineIncludesItsEnd() {
    assertEquals(4, SuggestionParts.line("abc\ndef\n"))
    assertEquals(1, SuggestionParts.line("\nabc"))
    assertEquals(3, SuggestionParts.line("abc"))
    assertEquals(0, SuggestionParts.line(""))
  }
}
