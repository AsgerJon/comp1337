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
  private val ps = Prompt("P", "S", listOf())

  private val client = object : ModelBackend {
    override fun complete(
      prompt: Prompt,
      config: CompletionConfig,
    ): Completion? {
      completes += config
      return Completion("${prompt.prefix}|${prompt.suffix}", false)
    }

    override fun warmupOnce(
      prompt: Prompt,
      config: CompletionConfig,
    ): Boolean {
      warmups += config
      warmPrompts += prompt
      return warmed
    }
  }

  private val warmPrompts = mutableListOf<Prompt>()

  private val external = mutableListOf<CompletionConfig>()

  private val routing = RoutingBackend(
    client,
    {
      resolved += it
      it.withManagedEndpoint("http://127.0.0.1:7000", "k", 999)
    },
    {
      external += it
      it.withApiKey("token")
    },
  )

  @Test
  fun externalModeGoesToTheConfiguredServerWithItsToken() {
    val c = config { mode = "external" }
    assertEquals("P|S", routing.complete(ps, c)?.text)
    assertTrue(routing.warmupOnce(ps, c))
    val expected = c.withApiKey("token")
    assertEquals(listOf(expected), completes)
    assertEquals(listOf(expected), warmups)
    assertEquals(listOf(c, c), external)
    assertTrue(resolved.isEmpty())
  }

  @Test
  fun managedModeGoesToTheManagedServer() {
    val c = config {}
    warmed = false
    assertEquals("P|S", routing.complete(ps, c)?.text)
    assertFalse(routing.warmupOnce(ps, c))
    for (sent in completes + warmups) {
      assertEquals("http://127.0.0.1:7000", sent.endpoint)
      assertEquals(999, sent.timeoutMs)
      assertEquals("k", sent.apiKey)
      assertSame(Backend.LLAMACPP, sent.backend)
    }
    assertEquals(listOf(c, c), resolved)
    assertTrue(external.isEmpty())
    assertEquals(listOf(ps), warmPrompts)
  }
}
