package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadSlotTest {
  private val slot = DownloadSlot()
  private var cancels = 0

  @Test
  fun onlyOneDownloadGetsTheSlot() {
    assertTrue(slot.take(ManagedModel.QWEN_1_5B))
    assertFalse(slot.take(ManagedModel.QWEN_7B))
    assertFalse(slot.take(ManagedModel.QWEN_1_5B))
    slot.free()
    assertTrue(slot.take(ManagedModel.QWEN_7B))
    assertFalse(slot.take(ManagedModel.QWEN_1_5B))
  }

  @Test
  fun cancelReachesTheDownloadThatHasTheSlot() {
    slot.take(ManagedModel.QWEN_1_5B)
    slot.cancelWith { cancels += 1 }
    assertEquals(0, cancels)
    slot.cancel()
    assertEquals(1, cancels)
  }

  @Test
  fun aCancelBeforeTheDownloadRunsIsCarriedOutWhenItDoes() {
    slot.take(ManagedModel.QWEN_1_5B)
    slot.cancel()
    assertEquals(0, cancels)
    slot.cancelWith { cancels += 1 }
    assertEquals(1, cancels)
  }

  @Test
  fun aCancelWithNoDownloadDoesNothingAndIsNotKept() {
    slot.cancel()
    slot.take(ManagedModel.QWEN_1_5B)
    slot.cancelWith { cancels += 1 }
    assertEquals(0, cancels)
  }

  @Test
  fun aFreedSlotForgetsHowToCancelAndThatItWasCancelled() {
    slot.take(ManagedModel.QWEN_1_5B)
    slot.cancelWith { cancels += 1 }
    slot.cancel()
    slot.free()
    slot.cancel()
    assertEquals(1, cancels)
    // The next download is not cancelled by what was said before it.
    slot.take(ManagedModel.QWEN_7B)
    slot.cancelWith { cancels += 10 }
    assertEquals(1, cancels)
    slot.cancel()
    assertEquals(11, cancels)
  }
}
