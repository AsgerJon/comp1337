package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CompletionConfigTest {
  @Test
  fun defaultsAreValidAndCopiedThrough() {
    val c = defaultConfig()
    assertTrue(c.enabled)
    assertSame(ServerMode.MANAGED, c.mode)
    assertSame(ManagedModel.QWEN_1_5B, c.managedModel)
    assertTrue(c.useGpu)
    assertTrue(c.recordFeedback)
    assertFalse(c.recordWords)
    assertEquals(30, c.keepSeconds)
    assertTrue(c.useHistory)
    assertEquals(60_000, c.historyChars)
    assertSame(Backend.OPENAI, c.backend)
    assertEquals("http://127.0.0.1:1234/v1", c.endpoint)
    assertEquals("qwen2.5-coder-1.5b", c.model)
    assertSame(FimTemplate.QWEN, c.fimTemplate)
    assertEquals(64, c.maxTokens)
    assertEquals(4000, c.prefixChars)
    assertEquals(1000, c.suffixChars)
    assertEquals(1500, c.timeoutMs)
    assertEquals(100, c.debounceMs)
  }

  @Test
  fun nonDefaultValuesAreCopiedThrough() {
    val c = config {
      enabled = false
      mode = "external"
      managedModel = "qwen2.5-coder-7b"
      useGpu = false
      recordFeedback = false
      recordWords = true
      useHistory = false
      backend = "llamacpp"
      fimTemplate = "codestral"
    }
    assertFalse(c.enabled)
    assertSame(ServerMode.EXTERNAL, c.mode)
    assertSame(ManagedModel.QWEN_7B, c.managedModel)
    assertFalse(c.useGpu)
    assertFalse(c.recordFeedback)
    assertTrue(c.recordWords)
    assertFalse(c.useHistory)
    assertSame(Backend.LLAMACPP, c.backend)
    assertSame(FimTemplate.CODESTRAL, c.fimTemplate)
  }

  @Test
  fun theHistoryBudgetFitsTheManagedContext() {
    assertEquals(60_000, config {}.historyBudget)
    assertEquals(86_016, config { historyChars = 300_000 }.historyBudget)
    assertEquals(
      36_864,
      config {
        historyChars = 300_000
        managedModel = "qwen2.5-coder-7b"
      }.historyBudget,
    )
    assertEquals(
      300_000,
      config {
        mode = "external"
        historyChars = 300_000
      }.historyBudget,
    )
  }

  @Test
  fun modelNameIsWhicheverModelAnswers() {
    assertEquals("qwen2.5-coder-1.5b", config {}.modelName)
    val external = config {
      mode = "external"
      model = "my-own"
    }
    assertEquals("my-own", external.modelName)
    assertEquals(
      "qwen2.5-coder-7b",
      config { managedModel = "qwen2.5-coder-7b" }.modelName,
    )
  }

  @Test
  fun managedModeIgnoresTheExternalServerFields() {
    val c = config {
      endpoint = "http://example.com/v1"
      model = ""
    }
    assertSame(ServerMode.MANAGED, c.mode)
    assertEquals("http://example.com/v1", c.endpoint)
  }

  @Test
  fun managedEndpointSwitchesToLlamacppAndKeepsTheRest() {
    val c = config { maxTokens = 9 }
    val routed =
      c.withManagedEndpoint("http://127.0.0.1:4242", "k", 4_500)
    assertEquals(4_500, routed.timeoutMs)
    assertEquals("k", routed.apiKey)
    assertEquals("", c.apiKey)
    assertEquals(1_500, c.timeoutMs)
    assertSame(Backend.LLAMACPP, routed.backend)
    assertEquals("http://127.0.0.1:4242", routed.endpoint)
    assertEquals(9, routed.maxTokens)
    assertSame(ServerMode.MANAGED, routed.mode)
    assertSame(Backend.OPENAI, c.backend)
  }

  @Test
  fun aTokenIsAddedOnlyIfItCanBeSent() {
    val c = config { mode = "external" }
    val keyed = c.withApiKey("!sk-AZaz09_~")
    assertEquals("!sk-AZaz09_~", keyed.apiKey)
    assertEquals(c, keyed.withApiKey(""))
    for (bad in listOf("a b", "a\nb", "a\u007fb", "\u00e6")) {
      val e = assertFailsWith<Comp1337Exception> { c.withApiKey(bad) }
      assertEquals(
        "API token may only hold visible ASCII characters, without " +
          "spaces",
        e.reason,
      )
      assertFalse(e.reason.contains(bad))
    }
    assertNull(CompletionConfig.apiKeyProblem(""))
  }

  @Test
  fun endpointAndModelAreNormalized() {
    val c = config {
      endpoint = "  http://localhost:8080/v1//  "
      model = "  my-model \t"
    }
    assertEquals("http://localhost:8080/v1", c.endpoint)
    assertEquals("my-model", c.model)
  }

  @Test
  fun rangesAreAsDocumented() {
    assertEquals(1..1024, CompletionConfig.MAX_TOKENS_RANGE)
    assertEquals(0..64_000, CompletionConfig.PREFIX_CHARS_RANGE)
    assertEquals(0..64_000, CompletionConfig.SUFFIX_CHARS_RANGE)
    assertEquals(100..60_000, CompletionConfig.TIMEOUT_MS_RANGE)
    assertEquals(0..2_000, CompletionConfig.DEBOUNCE_MS_RANGE)
    assertEquals(1..600, CompletionConfig.KEEP_SECONDS_RANGE)
    assertEquals(1_000..300_000, CompletionConfig.HISTORY_CHARS_RANGE)
    assertEquals(4_096, CompletionConfig.HISTORY_RESERVE_TOKENS)
  }

  private class IntField(
    val name: String,
    val range: IntRange,
    val set: (Comp1337Settings.State, Int) -> Unit,
    val get: (CompletionConfig) -> Int,
  )

  private val intFields = listOf(
    IntField(
      "Max tokens",
      CompletionConfig.MAX_TOKENS_RANGE,
      { s, v -> s.maxTokens = v },
      { it.maxTokens },
    ),
    IntField(
      "Context (chars)",
      CompletionConfig.PREFIX_CHARS_RANGE,
      { s, v -> s.prefixChars = v },
      { it.prefixChars },
    ),
    IntField(
      "Code after the caret (chars)",
      CompletionConfig.SUFFIX_CHARS_RANGE,
      { s, v -> s.suffixChars = v },
      { it.suffixChars },
    ),
    IntField(
      "Timeout (ms)",
      CompletionConfig.TIMEOUT_MS_RANGE,
      { s, v -> s.timeoutMs = v },
      { it.timeoutMs },
    ),
    IntField(
      "Keep time (s)",
      CompletionConfig.KEEP_SECONDS_RANGE,
      { s, v -> s.keepSeconds = v },
      { it.keepSeconds },
    ),
    IntField(
      "History (chars)",
      CompletionConfig.HISTORY_CHARS_RANGE,
      { s, v -> s.historyChars = v },
      { it.historyChars },
    ),
    IntField(
      "Debounce (ms)",
      CompletionConfig.DEBOUNCE_MS_RANGE,
      { s, v -> s.debounceMs = v },
      { it.debounceMs },
    ),
  )

  @Test
  fun intFieldsAcceptBothRangeEnds() {
    for (f in intFields) {
      for (v in listOf(f.range.first, f.range.last)) {
        val c = config { f.set(this, v) }
        assertEquals(v, f.get(c), f.name)
      }
    }
  }

  @Test
  fun intFieldsRejectJustOutsideRange() {
    for (f in intFields) {
      for (v in listOf(f.range.first - 1, f.range.last + 1)) {
        val e = assertFailsWith<Comp1337Exception>(f.name) {
          config { f.set(this, v) }
        }
        assertEquals(
          "${f.name} is $v; must be in ${f.range.first}..${f.range.last}",
          e.reason,
        )
      }
    }
  }

  @Test
  fun openaiNeedsAModelButLlamacppDoesNot() {
    val e = assertFailsWith<Comp1337Exception> {
      config {
        mode = "external"
        model = " "
      }
    }
    assertEquals("Model id is required for 'openai'", e.reason)
    val c = config {
      mode = "external"
      backend = "llamacpp"
      model = ""
    }
    assertEquals("", c.model)
  }

  @Test
  fun unknownIdsAreRejected() {
    assertFailsWith<Comp1337Exception> { config { backend = "ollama" } }
    assertFailsWith<Comp1337Exception> { config { fimTemplate = "x" } }
    assertFailsWith<Comp1337Exception> { config { mode = "auto" } }
    assertFailsWith<Comp1337Exception> { config { managedModel = "x" } }
  }

  @Test
  fun badEndpointIsRejectedBeforeAnythingElse() {
    val e = assertFailsWith<Comp1337Exception> {
      config {
        mode = "external"
        endpoint = "http://example.com/v1"
        backend = "nope"
      }
    }
    assertEquals(
      "Endpoint host 'example.com' is not loopback; use 127.0.0.1, " +
        "[::1] or localhost",
      e.reason,
    )
  }

  @Test
  fun loopbackEndpointsAreAccepted() {
    val ok = listOf(
      "http://127.0.0.1:1234/v1",
      " http://127.0.0.1 ",
      "https://127.0.0.1",
      "HTTP://LOCALHOST:1",
      "http://localhost:1234/v1",
      "http://127.255.255.255",
      "http://127.9.9.9",
      "http://127.000.000.001",
      "http://[::1]:8080/v1",
      "http://[::ffff:127.0.0.1]/",
    )
    for (endpoint in ok) {
      assertNull(CompletionConfig.endpointProblem(endpoint), endpoint)
    }
  }

  private fun notLoopback(host: String): String =
    "Endpoint host '$host' is not loopback; use 127.0.0.1, [::1] or " +
      "localhost"

  @Test
  fun nonLoopbackHostsAreRejected() {
    val cases = mapOf(
      "http://example.com" to "example.com",
      "http://10.0.0.1" to "10.0.0.1",
      "http://128.0.0.1" to "128.0.0.1",
      "http://1.127.0.0" to "1.127.0.0",
      "http://[fe80::1]/" to "fe80::1",
      "http://localhost." to "localhost.",
      "http://127.0.0.a" to "127.0.0.a",
      "http://127.0000.0.1" to "127.0000.0.1",
      "http://127.0-1.0.a" to "127.0-1.0.a",
      "http://0127.0.0.1" to "0127.0.0.1",
      "http://127.0.0.1.example" to "127.0.0.1.example",
      "http://127.example" to "127.example",
      // Found by the fuzz tests: not an address, so Java asks DNS.
      "http://127." to "127.",
      "http://127.:1234/v1" to "127.",
      "http://127" to "127",
      "http://1." to "1.",
    )
    for ((endpoint, host) in cases) {
      assertEquals(
        notLoopback(host),
        CompletionConfig.endpointProblem(endpoint),
        endpoint,
      )
    }
  }

  @Test
  fun anAddressOnAnInterfaceThatIsNotThereIsNotLoopback() {
    // A '%' in an IPv6 address names a network interface; the fuzz
    // tests found that an unknown one made the check blow up.
    assertEquals(
      notLoopback("::1%nosuchinterface0"),
      CompletionConfig.endpointProblem("http://[::1%nosuchinterface0]:80"),
    )
  }

  @Test
  fun malformedEndpointsAreRejected() {
    val scheme = "Endpoint must start with http:// or https://"
    val cases = mapOf(
      "127.0.0.1:1234" to
        "Endpoint is not a valid URL: Illegal character in scheme name",
      "http://exa mple" to
        "Endpoint is not a valid URL: Illegal character in authority",
      "ftp://127.0.0.1" to scheme,
      "localhost:1234" to scheme,
      "" to scheme,
      "/v1" to scheme,
      "http:///v1" to "Endpoint has no host",
      "http://127.0.0.256" to "Endpoint has no host",
      "http://under_score:1/" to "Endpoint has no host",
    )
    for ((endpoint, problem) in cases) {
      assertEquals(
        problem,
        CompletionConfig.endpointProblem(endpoint),
        endpoint,
      )
    }
  }
}
