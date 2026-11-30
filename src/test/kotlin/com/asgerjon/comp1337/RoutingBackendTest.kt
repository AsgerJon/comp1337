package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class RoutingBackendTest {
  private val completes = mutableListOf<CompletionConfig>()
  private val warmups = mutableListOf<CompletionConfig>()
  private val resolved = mutableListOf<CompletionConfig>()
  private var warmed = true
  private val ps = Prompt("P", "S")

  private val client = object : ModelBackend {
    override fun complete(
      prompt: Prompt,
      config: CompletionConfig,
    ): Completion? {
      completes += config
      return Completion("${prompt.prefix}|${prompt.suffix}", false)
    }

    override fun warmupOnce(config: CompletionConfig): Boolean {
      warmups += config
      return warmed
    }
  }

  private val routing = RoutingBackend(client) {
    resolved += it
    "http://127.0.0.1:7000"
  }

  @Test
  fun externalModeGoesStraightToTheConfiguredServer() {
    val c = config { mode = "external" }
    assertEquals("P|S", routing.complete(ps, c)?.text)
    assertTrue(routing.warmupOnce(c))
    assertSame(c, completes.single())
    assertSame(c, warmups.single())
    assertTrue(resolved.isEmpty())
  }

  @Test
  fun managedModeGoesToTheManagedServer() {
    val c = config {}
    warmed = false
    assertEquals("P|S", routing.complete(ps, c)?.text)
    assertFalse(routing.warmupOnce(c))
    for (sent in completes + warmups) {
      assertEquals("http://127.0.0.1:7000", sent.endpoint)
      assertSame(Backend.LLAMACPP, sent.backend)
    }
    assertEquals(listOf(c, c), resolved)
  }
}
