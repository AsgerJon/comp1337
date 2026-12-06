package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class StatusTest {
  @Test
  fun kindsHaveSymbolsLabelsAndHeadlines() {
    assertEquals(
      listOf(
        "○ paused: Paused",
        "↓ needs download: Waiting for a download",
        "↓ downloading: Downloading",
        "… starting: Starting",
        "● ready: Running",
        "… thinking: Running",
        "⚠ slow: Running slowly",
        "⚠ error: Problem",
      ),
      StatusKind.entries.map { "${it.symbol} ${it.label}: ${it.headline}" },
    )
  }

  @Test
  fun aStatusRendersForTheStatusBar() {
    val s = Status(StatusKind.ERROR, "boom")
    assertEquals("comp1337 ⚠", s.text)
    assertEquals("comp1337: error. boom", s.tooltip)
  }

  @Test
  fun theBoardStartsWaitingAndNotifiesChangesOnly() {
    val board = StatusBoard()
    assertEquals(
      "comp1337: starting. Waiting for the first request",
      board.current().tooltip,
    )
    val heard = mutableListOf<String>()
    val handle = board.listen { heard += it.tooltip }
    board.show(StatusKind.STARTING, "Waiting for the first request")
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
    assertSame(StatusKind.STARTING, board.current().kind)
    assertEquals("Waiting for the first request", board.current().detail)
  }

  @Test
  fun whilePausedReportsAreIgnored() {
    val board = StatusBoard()
    val heard = mutableListOf<String>()
    board.listen { heard += it.tooltip }
    board.pause("until resumed")
    board.pause("until resumed")
    board.show(StatusKind.READY, "answered")
    board.restore(Status(StatusKind.ERROR, "boom"))
    assertSame(StatusKind.PAUSED, board.current().kind)
    assertEquals("until resumed", board.current().detail)
    board.resume(StatusKind.STARTING, "again")
    board.resume(StatusKind.STARTING, "again")
    board.show(StatusKind.READY, "answered")
    assertEquals(
      listOf(
        "comp1337: paused. until resumed",
        "comp1337: starting. again",
        "comp1337: ready. answered",
      ),
      heard,
    )
  }
}
