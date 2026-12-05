package com.asgerjon.comp1337

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FeedbackLedgerTest {
  @TempDir
  lateinit var dir: Path

  private var now = 1_000L
  private val log by lazy {
    FeedbackLog(dir.resolve("t.jsonl"), dir.resolve("old.jsonl")) { "t" }
  }
  private val ledger by lazy { FeedbackLedger(log) { now } }

  @Test
  fun anUntouchedSuggestionIsAcceptedOnceDue() {
    val text = "before|SUGGESTION|after"
    val entry = ledger.accepted(text, 7, 17, "a.py", "m1", 500) {
      "SUGGESTION"
    }
    assertEquals("SUGGESTION", entry.suggestion)
    assertEquals(1, ledger.waiting())
    now = 1_499
    assertEquals(0, ledger.judgeDue())
    assertEquals(1, ledger.waiting())
    now = 1_500
    assertEquals(1, ledger.judgeDue())
    assertEquals(0, ledger.waiting())
    val e = log.entries().single()
    assertSame(FeedbackLabel.ACCEPTED, e.label)
    assertEquals("SUGGESTION", e.suggestion)
    assertEquals("before|", e.before)
    assertEquals("|after", e.after)
    assertEquals("a.py", e.file)
    assertEquals("m1", e.model)
    assertEquals(0, ledger.judgeDue())
  }

  @Test
  fun editedOrDeletedSuggestionsAreDropped() {
    ledger.accepted("xSUGy", 1, 4, "f", "m", 0) { "SUg" }
    ledger.accepted("xSUGy", 1, 4, "f", "m", 0) { "" }
    ledger.accepted("xSUGy", 1, 4, "f", "m", 0) { null }
    assertEquals(0, ledger.judgeDue())
    assertEquals(0, ledger.waiting())
    assertTrue(log.entries().isEmpty())
  }

  @Test
  fun aWithdrawnSuggestionIsNeverRecorded() {
    val piece = ledger.accepted("xSUGy", 1, 3, "f", "m", 0) { "SU" }
    val other = ledger.accepted("xSUGy", 3, 4, "f", "m", 0) { "G" }
    assertTrue(ledger.withdraw(piece))
    assertEquals(1, ledger.waiting())
    assertFalse(ledger.withdraw(piece))
    assertFalse(ledger.undone(piece))
    assertEquals(1, ledger.judgeDue())
    assertEquals(listOf("G"), log.entries().map { it.suggestion })
    assertFalse(ledger.withdraw(other))
  }

  @Test
  fun anUndoRecordsANegativeAtOnce() {
    val entry = ledger.accepted("xSUGy", 1, 4, "f", "m", 10_000) { "SUG" }
    assertTrue(ledger.undone(entry))
    assertEquals(0, ledger.waiting())
    val e = log.entries().single()
    assertSame(FeedbackLabel.UNDONE, e.label)
    assertEquals("SUG", e.suggestion)
    assertEquals("x", e.before)
    assertEquals("y", e.after)
    assertFalse(ledger.undone(entry))
    assertEquals(1, log.entries().size)
  }

  @Test
  fun anUndoAfterJudgingChangesNothing() {
    val entry = ledger.accepted("xSUGy", 1, 4, "f", "m", 0) { "SUG" }
    ledger.judgeDue()
    assertFalse(ledger.undone(entry))
    assertEquals(
      listOf(FeedbackLabel.ACCEPTED),
      log.entries().map { it.label },
    )
  }

  @Test
  fun onlyDueSuggestionsAreChecked() {
    ledger.accepted("aXb", 1, 2, "f", "m", 100) { "X" }
    ledger.accepted("aYb", 1, 2, "f", "m", 300) { "Y" }
    ledger.accepted("aZb", 1, 2, "f", "m", 100) { "Z" }
    now += 200
    assertEquals(2, ledger.judgeDue())
    assertEquals(1, ledger.waiting())
    assertEquals(listOf("X", "Z"), log.entries().map { it.suggestion })
  }

  @Test
  fun theSurroundingsAreWindowed() {
    assertEquals(1_500, FeedbackLedger.BEFORE)
    assertEquals(500, FeedbackLedger.AFTER)
    val before = "p" + "b".repeat(1_500)
    val after = "a".repeat(500) + "q"
    ledger.accepted(before + "S" + after, 1_501, 1_502, "f", "m", 0) { "S" }
    ledger.judgeDue()
    val e = log.entries().single()
    assertEquals("b".repeat(1_500), e.before)
    assertEquals("a".repeat(500), e.after)
  }
}
