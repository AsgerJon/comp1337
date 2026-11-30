package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals

class ScopeCutTest {
  private val before = "def a():\n    x = "
  private val completion = "1\n    return x\n\ndef b():\n    y"
  private val text = before + completion + "\n"
  private val caret = before.length
  private val aEnd = text.indexOf("\n\ndef b")
  private val bStart = text.indexOf("def b")

  @Test
  fun aSuggestionStopsAtTheEndOfTheCurrentFunction() {
    assertEquals(
      "1\n    return x",
      ScopeCut.cut(completion, text, caret, listOf(0 to aEnd)),
    )
  }

  @Test
  fun theInnermostMultiLineSpanDecides() {
    val file = 0 to text.length
    assertEquals(
      "1\n    return x",
      ScopeCut.cut(completion, text, caret, listOf(0 to aEnd, file)),
    )
    assertEquals(
      "1\n    return x",
      ScopeCut.cut(completion, text, caret, listOf(file, 0 to aEnd)),
    )
  }

  @Test
  fun singleLineSpansAreIgnored() {
    val target = caret - 4 to caret + 1
    assertEquals(
      "1\n    return x",
      ScopeCut.cut(completion, text, caret, listOf(target, 0 to aEnd)),
    )
    val endsAtNewline = caret - 4 to caret + 1
    assertEquals('\n', text[caret + 1])
    assertEquals(
      completion,
      ScopeCut.cut(completion, text, caret, listOf(endsAtNewline)),
    )
  }

  @Test
  fun aSpanWithNoNewlineAfterItIsSingleLine() {
    assertEquals("bc", ScopeCut.cut("bc", "abc", 1, listOf(0 to 2)))
  }

  @Test
  fun aSpanStartingAtANewlineIsMultiLine() {
    val t = "x\n" + "abc"
    assertEquals(
      "a",
      ScopeCut.cut("abc", t, 2, listOf(1 to 3)),
    )
  }

  @Test
  fun noSpansOrSpansReachingPastTheSuggestionKeepItAll() {
    assertEquals(completion, ScopeCut.cut(completion, text, caret, listOf()))
    val whole = 0 to text.length
    assertEquals(
      completion,
      ScopeCut.cut(completion, text, caret, listOf(whole)),
    )
    val exact = 0 to caret + completion.length
    assertEquals(
      "tail  ",
      ScopeCut.cut("tail  ", "a\nb" + "tail  ", 3, listOf(0 to 9)),
    )
    assertEquals(
      completion,
      ScopeCut.cut(completion, text, caret, listOf(exact)),
    )
  }

  @Test
  fun theCutIsTrimmed() {
    assertEquals(
      "1\n    return x",
      ScopeCut.cut(completion, text, caret, listOf(0 to bStart)),
    )
  }
}
