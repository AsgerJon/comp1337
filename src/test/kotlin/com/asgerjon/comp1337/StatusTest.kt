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

  /** What [board] shows, as kind and detail. */
  private fun on(board: StatusBoard): String =
    "${board.current().kind.label}: ${board.current().detail}"

  @Test
  fun aStatusShownForAWhileCanBeDropped() {
    val board = StatusBoard()
    val asking = board.showDuring(StatusKind.THINKING, "asking")
    assertEquals("thinking: asking", on(board))
    asking.drop()
    assertEquals("starting: Waiting for the first request", on(board))
    // Dropped is dropped: once more changes nothing.
    board.show(StatusKind.READY, "fine")
    asking.drop()
    assertEquals("ready: fine", on(board))
  }

  @Test
  fun aStatusShownForAWhileCanEndWithAReport() {
    val board = StatusBoard()
    val heard = mutableListOf<String>()
    board.listen { heard += "${it.kind.label}: ${it.detail}" }
    board.showDuring(StatusKind.THINKING, "asking")
      .end(StatusKind.READY, "answered")
    assertEquals(listOf("thinking: asking", "ready: answered"), heard)
    assertEquals("ready: answered", on(board))
  }

  @Test
  fun aReportTakesThePlaceOfWhatIsRunning() {
    val board = StatusBoard()
    val asking = board.showDuring(StatusKind.THINKING, "asking")
    board.show(StatusKind.STARTING, "loading the model")
    assertEquals("starting: loading the model", on(board))
    // The request is not put back over the report.
    asking.drop()
    assertEquals("starting: loading the model", on(board))
    // And what it ends with is still news.
    asking.end(StatusKind.READY, "answered")
    assertEquals("ready: answered", on(board))
  }

  @Test
  fun ofTwoRequestsTheNewerOneIsShownWhileItRuns() {
    val board = StatusBoard()
    board.show(StatusKind.READY, "fine")
    val older = board.showDuring(StatusKind.THINKING, "asking a")
    val newer = board.showDuring(StatusKind.THINKING, "asking b")
    assertEquals("thinking: asking b", on(board))
    older.drop()
    assertEquals("thinking: asking b", on(board))
    newer.drop()
    assertEquals("ready: fine", on(board))
  }

  @Test
  fun ofTwoRequestsTheOlderOneIsShownOnceTheNewerIsOver() {
    val board = StatusBoard()
    board.show(StatusKind.READY, "fine")
    val older = board.showDuring(StatusKind.THINKING, "asking a")
    val newer = board.showDuring(StatusKind.THINKING, "asking b")
    newer.drop()
    assertEquals("thinking: asking a", on(board))
    older.drop()
    assertEquals("ready: fine", on(board))
  }

  @Test
  fun twoRequestsThatSayTheSameAreStillTwo() {
    val board = StatusBoard()
    board.show(StatusKind.READY, "fine")
    val heard = mutableListOf<String>()
    board.listen { heard += "${it.kind.label}: ${it.detail}" }
    val older = board.showDuring(StatusKind.THINKING, "asking")
    val newer = board.showDuring(StatusKind.THINKING, "asking")
    older.drop()
    assertEquals("thinking: asking", on(board))
    newer.drop()
    assertEquals(listOf("thinking: asking", "ready: fine"), heard)
  }

  @Test
  fun whatARequestEndsWithDoesNotHideANewerOne() {
    val board = StatusBoard()
    val older = board.showDuring(StatusKind.THINKING, "asking a")
    val newer = board.showDuring(StatusKind.THINKING, "asking b")
    older.end(StatusKind.READY, "a answered")
    assertEquals("thinking: asking b", on(board))
    newer.drop()
    assertEquals("ready: a answered", on(board))
  }

  @Test
  fun theOrderInWhichTwoRequestsMeetDoesNotChangeWhatIsShown() {
    // The older one ends before the newer one is on the board.
    val board = StatusBoard()
    val older = board.showDuring(StatusKind.THINKING, "asking a")
    older.end(StatusKind.READY, "a answered")
    val newer = board.showDuring(StatusKind.THINKING, "asking b")
    assertEquals("thinking: asking b", on(board))
    newer.drop()
    assertEquals("ready: a answered", on(board))
  }

  @Test
  fun theNewestEndIsTheReportThatStays() {
    val board = StatusBoard()
    val older = board.showDuring(StatusKind.THINKING, "asking a")
    val newer = board.showDuring(StatusKind.THINKING, "asking b")
    newer.end(StatusKind.READY, "b answered")
    assertEquals("thinking: asking a", on(board))
    older.end(StatusKind.SLOW, "a gave up")
    assertEquals("slow: a gave up", on(board))
  }

  @Test
  fun aPauseTakesWhatIsRunningOffTheBoard() {
    val board = StatusBoard()
    val heard = mutableListOf<String>()
    board.listen { heard += "${it.kind.label}: ${it.detail}" }
    val asking = board.showDuring(StatusKind.THINKING, "asking")
    board.pause("until resumed")
    assertEquals("paused: until resumed", on(board))
    // Neither way to be over shows anything during the pause.
    asking.end(StatusKind.READY, "answered")
    asking.drop()
    assertEquals("paused: until resumed", on(board))
    board.resume(StatusKind.STARTING, "again")
    assertEquals("starting: again", on(board))
    // Nor does the request come back after it.
    asking.drop()
    assertEquals(
      listOf(
        "thinking: asking",
        "paused: until resumed",
        "starting: again",
      ),
      heard,
    )
  }

  @Test
  fun whilePausedReportsAreIgnored() {
    val board = StatusBoard()
    val heard = mutableListOf<String>()
    board.listen { heard += it.tooltip }
    board.pause("until resumed")
    board.pause("until resumed")
    board.show(StatusKind.READY, "answered")
    board.showDuring(StatusKind.THINKING, "asking").drop()
    board.showDuring(StatusKind.THINKING, "asking")
      .end(StatusKind.READY, "answered")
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
