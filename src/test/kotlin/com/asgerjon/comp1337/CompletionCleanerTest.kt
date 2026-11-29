package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals

class CompletionCleanerTest {
  private fun clean(raw: String, suffix: String): String =
    CompletionCleaner.clean(raw, suffix)

  @Test
  fun blankOutputBecomesEmpty() {
    assertEquals("", clean("", ""))
    assertEquals("", clean("  \n\t ", "\nx"))
  }

  @Test
  fun trailingWhitespaceIsTrimmedButLeadingIsKept() {
    assertEquals("  foo", clean("  foo  \n\n", ""))
  }

  @Test
  fun midLineKeepsOnlyTheFirstLine() {
    assertEquals("abc", clean("abc   \ndef", "x"))
  }

  @Test
  fun midLineDropsRepeatedRestOfLine() {
    assertEquals("a, b", clean("a, b)", ")\nnext"))
    assertEquals("a, b", clean("a, b)\nmore", ")\nnext"))
    assertEquals("a", clean("a )", ")   \nnext"))
    assertEquals("a", clean("a)  \nmore", ")\n"))
    assertEquals("x", clean("x): pass", "  ): pass"))
  }

  @Test
  fun midLineKeepsTextThatDoesNotRepeat() {
    assertEquals("x", clean("x", " + y\n"))
  }

  @Test
  fun midLineCompletionThatOnlyRepeatsBecomesEmpty() {
    assertEquals("", clean(")", ")"))
    assertEquals("", clean("  )", ")\n"))
  }

  @Test
  fun endOfLineSingleLineIsUntouched() {
    assertEquals("foo", clean("foo", "\nfoo"))
  }

  @Test
  fun endOfLineDropsRepeatedFollowingLines() {
    assertEquals(
      "a = 1",
      clean("a = 1\n    return a", "\n    return a\n"),
    )
    assertEquals("x", clean("x\ny\nz", "\ny\n\n z\nw"))
  }

  @Test
  fun endOfLinePrefersTheLongestRepeat() {
    assertEquals("x", clean("x\nz\nz", "\nz\nz"))
  }

  @Test
  fun endOfLineAlwaysKeepsTheFirstLine() {
    assertEquals("y", clean("y\ny", "\ny\ny"))
  }

  @Test
  fun endOfLineRepeatIsBoundedBySuffixLines() {
    assertEquals("a\nb", clean("a\nb\nc", "\nc"))
  }

  @Test
  fun endOfLineWithoutMatchKeepsEverything() {
    assertEquals("x\ny", clean("x\ny", "\nq"))
    assertEquals("a\nb", clean("a\nb", ""))
  }

  @Test
  fun endOfLineMatchMustBeAtTheEnd() {
    assertEquals("a\nq\nb", clean("a\nq\nb", "\nq"))
  }

  @Test
  fun endOfLineTrimsWhatIsLeft() {
    assertEquals("a", clean("a  \nb", "\nb"))
  }

  @Test
  fun endOfLineBlankFirstLineAfterDropBecomesEmpty() {
    assertEquals("", clean("\nb", "\nb"))
  }
}
