package com.asgerjon.comp1337

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class StyleLedgerTest {
  @TempDir
  lateinit var dir: Path

  private var now = 1_000L
  private val memory by lazy { StyleMemory(dir.resolve("m.jsonl")) { "t" } }
  private val ledger by lazy { StyleLedger(memory) { now } }

  @Test
  fun aSuggestionIsJudgedOnceItIsDue() {
    val text = "before|SUGGESTION|after"
    var stood: String? = "SUGGESTION"
    ledger.accepted(text, 7, 17, "a.py", "m1", 500) { stood }
    assertEquals(1, ledger.waiting())
    now = 1_499
    assertEquals(0, ledger.judgeDue())
    assertEquals(1, ledger.waiting())
    now = 1_500
    stood = "SUGGESTIOn"
    assertEquals(1, ledger.judgeDue())
    assertEquals(0, ledger.waiting())
    val e = memory.entries().single()
    assertSame(StyleOutcome.KEPT, e.outcome)
    assertEquals("SUGGESTION", e.offered)
    assertEquals("SUGGESTIOn", e.kept)
    assertEquals("before|", e.before)
    assertEquals("|after", e.after)
    assertEquals("a.py", e.file)
    assertEquals("m1", e.model)
    assertEquals(0, ledger.judgeDue())
  }

  @Test
  fun anUndoneSuggestionIsRecordedAsErased() {
    ledger.accepted("xSUGy", 1, 4, "f", "m", 0) { "" }
    assertEquals(1, ledger.judgeDue())
    val e = memory.entries().single()
    assertSame(StyleOutcome.ERASED, e.outcome)
    assertEquals("", e.kept)
  }

  @Test
  fun aRewrittenSuggestionIsErasedWithoutTheNewText() {
    ledger.accepted("xSUGy", 1, 4, "f", "m", 0) { "zzzzzz" }
    ledger.judgeDue()
    val e = memory.entries().single()
    assertSame(StyleOutcome.ERASED, e.outcome)
    assertEquals("", e.kept)
  }

  @Test
  fun aVanishedDocumentIsDroppedUnjudged() {
    ledger.accepted("xSUGy", 1, 4, "f", "m", 0) { null }
    assertEquals(0, ledger.judgeDue())
    assertEquals(0, ledger.waiting())
    assertEquals(listOf<StyleEntry>(), memory.entries())
  }

  @Test
  fun onlyDueSuggestionsAreJudged() {
    ledger.accepted("aXb", 1, 2, "f", "m", 100) { "X" }
    ledger.accepted("aYb", 1, 2, "f", "m", 300) { "Y" }
    ledger.accepted("aZb", 1, 2, "f", "m", 100) { "Z" }
    now += 200
    assertEquals(2, ledger.judgeDue())
    assertEquals(1, ledger.waiting())
    assertEquals(listOf("X", "Z"), memory.entries().map { it.kept })
  }

  @Test
  fun theSurroundingsAreWindowed() {
    val before = "p" + "b".repeat(1_500)
    val after = "a".repeat(500) + "q"
    ledger.accepted(before + "S" + after, 1_501, 1_502, "f", "m", 0) { "S" }
    ledger.judgeDue()
    val e = memory.entries().single()
    assertEquals("b".repeat(1_500), e.before)
    assertEquals("a".repeat(500), e.after)
  }
}
