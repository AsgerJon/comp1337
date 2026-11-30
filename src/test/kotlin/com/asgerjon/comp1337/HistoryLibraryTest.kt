package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryLibraryTest {
  private fun entry(file: String, suggestion: String) = FeedbackEntry(
    "t", FeedbackLabel.ACCEPTED, file, "m", "", suggestion, "",
  )

  private fun sized(n: Int, size: Int) = entry("f$n.py", "$n".padEnd(size))

  @Test
  fun constants() {
    assertEquals(300, HistoryLibrary.SHOWN_BEFORE)
    assertEquals(100, HistoryLibrary.SHOWN_AFTER)
    assertEquals(75, HistoryLibrary.REFILL_PERCENT)
  }

  @Test
  fun anEntryIsShownWithTrimmedSurroundings() {
    val e = FeedbackEntry(
      "t", FeedbackLabel.ACCEPTED, "a.py", "m",
      "b".repeat(400) + "B", "SUG", "A" + "a".repeat(200),
    )
    assertEquals(
      "b".repeat(299) + "B" + "SUG" + "A" + "a".repeat(99),
      HistoryLibrary.text(e),
    )
  }

  @Test
  fun endings() {
    assertEquals(".py", HistoryLibrary.ending("a.py"))
    assertEquals(".kt", HistoryLibrary.ending("x.y.kt"))
    assertEquals("", HistoryLibrary.ending("Makefile"))
  }

  @Test
  fun filesAreNumberedOldestFirstWithTheirEndings() {
    val files = HistoryLibrary().files(
      listOf(entry("a.py", "one"), entry("Makefile", "two")),
      1_000,
    )
    assertEquals(listOf("kept_1.py", "kept_2"), files.map { it.name })
    assertEquals(listOf("one", "two"), files.map { it.text })
  }

  @Test
  fun newAcceptsAreAppendedWithoutTouchingTheStart() {
    val library = HistoryLibrary()
    val first = (1..3).map { sized(it, 100) }
    assertEquals(3, library.files(first, 400).size)
    val more = first + sized(4, 100)
    val files = library.files(more, 400)
    assertEquals(listOf("1", "2", "3", "4"), files.map { it.text.trim() })
  }

  @Test
  fun overflowingResetsToTheNewestThatFillTheRefillShare() {
    val library = HistoryLibrary()
    val all = (1..5).map { sized(it, 100) }
    val files = library.files(all, 400)
    assertEquals(listOf("3", "4", "5"), files.map { it.text.trim() })
    assertEquals(listOf("kept_1.py", "kept_2.py", "kept_3.py"),
      files.map { it.name })
    val next = all + sized(6, 100)
    assertEquals(
      listOf("3", "4", "5", "6"),
      library.files(next, 400).map { it.text.trim() },
    )
  }

  @Test
  fun anExactFitNeitherResetsNorStopsTheRefill() {
    val library = HistoryLibrary()
    val four = (1..4).map { sized(it, 100) }
    assertEquals(4, library.files(four, 400).size)
    val fresh = HistoryLibrary()
    val three = (1..5).map { sized(it, 100) }
    assertEquals(3, fresh.files(three, 401).size)
  }

  @Test
  fun anOversizedEntryEmptiesTheLibraryUntilSmallerOnesCome() {
    val library = HistoryLibrary()
    val big = listOf(sized(1, 500))
    assertEquals(listOf<HistoryFile>(), library.files(big, 400))
    val next = listOf(sized(1, 500), sized(2, 100))
    val texts = library.files(next, 400).map { it.text.trim() }
    assertEquals(listOf("2"), texts)
  }

  @Test
  fun aDroppedLibraryStaysDroppedUntilTheNextReset() {
    val library = HistoryLibrary()
    val big = listOf(sized(1, 500))
    library.files(big, 400)
    assertEquals(listOf<HistoryFile>(), library.files(big, 1_000))
  }

  @Test
  fun aShrunkLogStartsOver() {
    val library = HistoryLibrary()
    val all = (1..5).map { sized(it, 100) }
    library.files(all, 400)
    val after = listOf(sized(9, 100))
    val texts = library.files(after, 400).map { it.text.trim() }
    assertEquals(listOf("9"), texts)
  }
}
