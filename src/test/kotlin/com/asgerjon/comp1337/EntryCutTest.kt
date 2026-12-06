package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EntryCutTest {
  /** What the history keeps of [inserted]. */
  private fun kept(inserted: String): String =
    inserted.take(EntryCut.length(inserted))

  @Test
  fun anEntryEndsWhereItsLineEnds() {
    assertEquals("alpha beta", kept("alpha beta\nsecond line\nthird"))
    assertEquals(" beta gamma", kept(" beta gamma\nsecond"))
    assertEquals("alpha", kept("alpha\n"))
    assertEquals("alpha", kept("alpha"))
    assertEquals("a  ", kept("a  \n  b"))
  }

  @Test
  fun aBlankStartIsPartOfTheEntry() {
    assertEquals("\n  second line", kept("\n  second line\nthird"))
    assertEquals("\n\n\t x", kept("\n\n\t x\ny"))
    assertEquals("  \n  x", kept("  \n  x"))
  }

  @Test
  fun blanksAloneAreNoEntry() {
    assertEquals(0, EntryCut.length(""))
    assertEquals(0, EntryCut.length("\n"))
    assertEquals(0, EntryCut.length("  "))
    assertEquals(0, EntryCut.length(" \t\n  \n"))
  }

  @Test
  fun aPieceGoesOnWithTheLineBeforeIt() {
    assertTrue(EntryCut.goesOn(" beta"))
    assertTrue(EntryCut.goesOn("x"))
    assertTrue(EntryCut.goesOn("  \nnext"))
  }

  @Test
  fun aPieceThatStartsWithALineEndStartsAnew() {
    assertFalse(EntryCut.goesOn("\n"))
    assertFalse(EntryCut.goesOn("\n  second line"))
    assertFalse(EntryCut.goesOn(""))
  }
}
