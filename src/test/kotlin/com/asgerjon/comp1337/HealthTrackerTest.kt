package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HealthTrackerTest {
  private fun timeoutMessage(n: Int, ms: Int): String =
    "$n requests in a row got no answer within $ms ms. Raise the " +
      "timeout, use a smaller model, or check the server."

  @Test
  fun thresholdMustBePositive() {
    for (bad in listOf(0, -1)) {
      val e = assertFailsWith<IllegalArgumentException> {
        HealthTracker(bad)
      }
      assertEquals("timeoutThreshold must be positive, got $bad", e.message)
    }
    HealthTracker(1)
  }

  @Test
  fun successWithoutProblemIsSilent() {
    val t = HealthTracker(2)
    assertNull(t.success())
    assertNull(t.success())
  }

  @Test
  fun failuresCarryTheirFixAndOthersCarryNone() {
    val t = HealthTracker(1)
    val fixable = assertNotNull(t.failure("missing", Fix.INSTALL_MANAGED))
    assertEquals(Fix.INSTALL_MANAGED, fixable.fix)
    assertNull(assertNotNull(t.success()).fix)
    assertNull(assertNotNull(t.timeout(100)).fix)
  }

  @Test
  fun eachDistinctFailureIsAnnouncedOnce() {
    val t = HealthTracker(2)
    val first = assertNotNull(t.failure("down", null))
    assertEquals("down", first.message)
    assertTrue(first.isProblem)
    assertNull(t.failure("down", null))
    assertEquals("other", assertNotNull(t.failure("other", null)).message)
    assertEquals("down", assertNotNull(t.failure("down", null)).message)
  }

  @Test
  fun recoveryIsAnnouncedOnceAndClearsTheProblem() {
    val t = HealthTracker(2)
    t.failure("down", null)
    val recovered = assertNotNull(t.success())
    assertEquals(
      "Model server is answering again (was: down)",
      recovered.message,
    )
    assertFalse(recovered.isProblem)
    assertNull(t.success())
    assertNotNull(t.failure("down", null))
  }

  @Test
  fun timeoutsAreAnnouncedWhenTheRunReachesTheThreshold() {
    val t = HealthTracker(3)
    assertNull(t.timeout(1500))
    assertNull(t.timeout(1500))
    val notice = assertNotNull(t.timeout(1500))
    assertEquals(timeoutMessage(3, 1500), notice.message)
    assertTrue(notice.isProblem)
    assertNull(t.timeout(1500))
    assertNull(t.timeout(1500))
  }

  @Test
  fun thresholdOfOneAnnouncesTheFirstTimeout() {
    val t = HealthTracker(1)
    assertEquals(
      timeoutMessage(1, 200),
      assertNotNull(t.timeout(200)).message,
    )
  }

  @Test
  fun successResetsTheTimeoutRun() {
    val t = HealthTracker(2)
    assertNull(t.timeout(100))
    assertNull(t.success())
    assertNull(t.timeout(100))
    assertNotNull(t.timeout(100))
    assertNotNull(t.success())
    assertNull(t.timeout(100))
    assertNotNull(t.timeout(100))
  }

  @Test
  fun failureDoesNotResetTheTimeoutRun() {
    val t = HealthTracker(2)
    assertNull(t.timeout(100))
    assertNotNull(t.failure("down", null))
    assertNotNull(t.timeout(100))
  }
}
