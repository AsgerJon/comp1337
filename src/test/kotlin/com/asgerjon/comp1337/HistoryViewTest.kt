package com.asgerjon.comp1337

import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryViewTest {
  @Test
  fun recordedTimesAreShownInTheGivenZone() {
    assertEquals(
      "2026-12-04 10:03",
      HistoryView.time(
        "2026-12-04T09:03:19.163Z",
        ZoneId.of("Europe/Copenhagen"),
      ),
    )
    assertEquals(
      "2026-07-01 23:59",
      HistoryView.time("2026-07-01T23:59:59Z", ZoneOffset.UTC),
    )
  }

  @Test
  fun anythingElseIsShownAsItIs() {
    assertEquals("T1", HistoryView.time("T1", ZoneOffset.UTC))
    assertEquals("", HistoryView.time("", ZoneOffset.UTC))
  }

  @Test
  fun anInstantTooFarOffForADateIsShownAsItIs() {
    val last = "+1000000000-12-31T23:59:59.999999999Z"
    assertEquals(last, HistoryView.time(last, ZoneOffset.UTC))
    val first = "-1000000000-01-01T00:00:00Z"
    assertEquals(first, HistoryView.time(first, ZoneId.of("+18:00")))
  }

  @Test
  fun theSummaryIsTheFirstLineAndACount() {
    assertEquals("return x", HistoryView.summary("return x"))
    assertEquals("a = 1", HistoryView.summary("\n  a = 1  \n"))
    assertEquals("a (+1 line)", HistoryView.summary("a\n  b"))
    assertEquals("a (+2 lines)", HistoryView.summary("  a\n  b\n  c\n"))
    assertEquals("a (+3 lines)", HistoryView.summary("a\nb\n\nd"))
    assertEquals("", HistoryView.summary(""))
  }

  @Test
  fun statsSayHowMuchThereIs() {
    assertEquals(
      "Records: 412 kept, 37 undone, 1.3 MB on disk",
      HistoryView.stats(412, 37, 1_300_000),
    )
  }
}
