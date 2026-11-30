package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class StyleTest {
  @Test
  fun likenessIsDifflibScaled() {
    assertEquals(1.0, Likeness.ratio("", ""))
    assertEquals(1.0, Likeness.ratio("abc", "abc"))
    assertEquals(0.0, Likeness.ratio("abc", ""))
    assertEquals(0.0, Likeness.ratio("", "abc"))
    assertEquals(0.0, Likeness.ratio("abc", "xyz"))
    assertEquals(4.0 / 6, Likeness.ratio("abc", "abd"))
    assertEquals(2.0 / 3, Likeness.ratio("a", "ab"))
    assertEquals(6.0 / 8, Likeness.ratio("axbyc", "abc"))
    assertEquals(6.0 / 8, Likeness.ratio("abc", "axbyc"))
    assertEquals(2.0 / 6, Likeness.ratio("abc", "cba"))
    assertEquals(6.0 / 10, Likeness.ratio("abcde", "zbcdy"))
  }

  @Test
  fun judgingKeepsWhatStillLooksLikeTheSuggestion() {
    assertEquals(0.5, StyleJudge.KEPT_LIKENESS)
    assertSame(StyleOutcome.KEPT, StyleJudge.outcome("x = 1", "x = 1"))
    assertSame(StyleOutcome.KEPT, StyleJudge.outcome("ab", "cb"))
    assertSame(StyleOutcome.ERASED, StyleJudge.outcome("abc", "xyb"))
    assertSame(StyleOutcome.ERASED, StyleJudge.outcome("x", ""))
    assertSame(StyleOutcome.ERASED, StyleJudge.outcome("  ", "  "))
  }

  @Test
  fun outcomeIds() {
    assertEquals("kept", StyleOutcome.KEPT.id)
    assertEquals("erased", StyleOutcome.ERASED.id)
    assertSame(StyleOutcome.KEPT, StyleOutcome.fromId("kept"))
    assertSame(StyleOutcome.ERASED, StyleOutcome.fromId("erased"))
    assertNull(StyleOutcome.fromId("Kept"))
  }

  @Test
  fun wordsAreIdentifiersAndKeywords() {
    assertEquals(
      setOf("def", "add", "a", "b", "return", "_x9"),
      StyleMemory.words("def add(a, b):\n  return a+b # 42 _x9"),
    )
    assertEquals(setOf<String>(), StyleMemory.words("( 1 + 2 )"))
  }

  @Test
  fun anEntryIsShownWithTrimmedSurroundings() {
    val e = StyleEntry(
      "t", StyleOutcome.KEPT, "f", "m",
      "b".repeat(900) + "B", "o", "KEPT", "A" + "a".repeat(400),
    )
    assertEquals(
      "b".repeat(799) + "B" + "KEPT" + "A" + "a".repeat(299),
      StyleMemory.show(e),
    )
  }
}
