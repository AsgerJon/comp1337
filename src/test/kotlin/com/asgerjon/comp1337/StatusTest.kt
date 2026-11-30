package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class StatusTest {
  @Test
  fun kindsHaveSymbolsAndLabels() {
    assertEquals(
      listOf(
        "○ off", "↓ needs download", "↓ downloading",
        "… starting llama-server", "● ready", "… thinking", "⚠ slow",
        "⚠ error",
      ),
      StatusKind.entries.map { "${it.symbol} ${it.label}" },
    )
  }

  @Test
  fun aStatusRendersForTheStatusBar() {
    val s = Status(StatusKind.ERROR, "boom")
    assertEquals("comp1337 ⚠", s.text)
    assertEquals("comp1337: error. boom", s.tooltip)
  }

  @Test
  fun theBoardStartsReadyAndNotifiesChangesOnly() {
    val board = StatusBoard()
    assertEquals("comp1337: ready. No request yet", board.current().tooltip)
    val heard = mutableListOf<String>()
    val handle = board.listen { heard += it.tooltip }
    board.show(StatusKind.READY, "No request yet")
    board.show(StatusKind.THINKING, "a")
    board.show(StatusKind.THINKING, "a")
    board.show(StatusKind.THINKING, "b")
    board.show(StatusKind.ERROR, "b")
    assertEquals(
      listOf(
        "comp1337: thinking. a",
        "comp1337: thinking. b",
        "comp1337: error. b",
      ),
      heard,
    )
    assertSame(StatusKind.ERROR, board.current().kind)
    handle.close()
    board.show(StatusKind.READY, "x")
    assertEquals(3, heard.size)
    assertEquals("x", board.current().detail)
  }

  @Test
  fun restorePutsAStatusBack() {
    val board = StatusBoard()
    val before = board.current()
    board.show(StatusKind.THINKING, "asking")
    board.restore(before)
    assertSame(StatusKind.READY, board.current().kind)
    assertEquals("No request yet", board.current().detail)
  }
}
