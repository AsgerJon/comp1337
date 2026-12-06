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
  fun aStatusShownForAWhileCanBePutBack() {
    val board = StatusBoard()
    val undo = board.showDuring(StatusKind.THINKING, "asking")
    assertSame(StatusKind.THINKING, board.current().kind)
    assertEquals("asking", board.current().detail)
    undo.run()
    assertSame(StatusKind.STARTING, board.current().kind)
    assertEquals("Waiting for the first request", board.current().detail)
  }

  @Test
  fun aNewerReportIsNotOverwrittenByPuttingBack() {
    val board = StatusBoard()
    val undo = board.showDuring(StatusKind.THINKING, "asking")
    board.show(StatusKind.READY, "warmed up")
    undo.run()
    assertSame(StatusKind.READY, board.current().kind)
    assertEquals("warmed up", board.current().detail)
  }

  @Test
  fun twoRequestsPuttingBackLeaveNoThinkingBehind() {
    val board = StatusBoard()
    board.show(StatusKind.READY, "fine")
    val first = board.showDuring(StatusKind.THINKING, "asking")
    // The second replaces a status that says the same.
    val second = board.showDuring(StatusKind.THINKING, "asking")
    first.run()
    assertSame(StatusKind.READY, board.current().kind)
    second.run()
    assertSame(StatusKind.READY, board.current().kind)
    assertEquals("fine", board.current().detail)
  }

  @Test
  fun whilePausedReportsAreIgnored() {
    val board = StatusBoard()
    val heard = mutableListOf<String>()
    board.listen { heard += it.tooltip }
    board.pause("until resumed")
    board.pause("until resumed")
    board.show(StatusKind.READY, "answered")
    board.showDuring(StatusKind.THINKING, "asking").run()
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
