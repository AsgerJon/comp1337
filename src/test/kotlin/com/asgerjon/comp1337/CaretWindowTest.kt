package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CaretWindowTest {
  private val narrow = config {
    prefixChars = 3
    suffixChars = 2
  }

  private fun window(text: String, caret: Int): Pair<String, String>? =
    CaretWindow.around(text, caret, narrow, "f.py")
      ?.let { it.prefix to it.suffix }

  @Test
  fun takesTheConfiguredCharsAroundTheCaret() {
    assertEquals("bcd" to "ef", window("abcdefgh", 4))
  }

  @Test
  fun clampsAtDocumentStart() {
    assertEquals("" to "ab", window("abcdefgh", 0))
    assertEquals("ab" to "cd", window("abcdefgh", 2))
    assertEquals("abc" to "de", window("abcdefgh", 3))
  }

  @Test
  fun clampsAtDocumentEnd() {
    assertEquals("fgh" to "", window("abcdefgh", 8))
    assertEquals("efg" to "h", window("abcdefgh", 7))
    assertEquals("def" to "gh", window("abcdefgh", 6))
  }

  @Test
  fun staleOffsetsGiveNothing() {
    assertNull(window("abc", -1))
    assertNull(window("abc", 4))
    assertNotNull(window("abc", 3))
    assertNotNull(window("abc", 0))
  }

  @Test
  fun whitespaceOnlyGivesNothing() {
    assertNull(window("  \n  ", 2))
    assertNull(window("", 0))
  }

  @Test
  fun eitherSideWithTextIsEnough() {
    assertEquals(" " to " x", window("  x", 1))
    assertEquals("x " to " ", window("x  ", 2))
  }

  @Test
  fun zeroWidthWindowsAreAllowed() {
    val none = config {
      prefixChars = 0
      suffixChars = 0
    }
    assertNull(CaretWindow.around("abc", 1, none, "f.py"))
    val prefixOnly = config {
      prefixChars = 10
      suffixChars = 0
    }
    val w = assertNotNull(CaretWindow.around("abc", 1, prefixOnly, "g.kt"))
    assertEquals("a" to "", w.prefix to w.suffix)
    assertEquals("g.kt", w.fileName)
  }
}
