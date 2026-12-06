package com.asgerjon.comp1337

import com.google.gson.JsonParser
import org.junit.jupiter.api.Timeout
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * No test here depends on how fast the machine is. A server that is to
 * be too slow does not answer until the test lets it; every other
 * answer has a minute, which never runs out. A test that waited for
 * something that never comes would not end, so the time limit turns
 * that into a failure.
 */
@Timeout(120)
class ModelClientTest {
  private val server = FakeModelServer()
  private val client = ModelClient(PATIENT_MS)
  private val ps = Prompt("P", "S", listOf())
  private val warm = Prompt("def warmup(", "):\n  pass\n", listOf())

  @AfterTest
  fun stop() {
    server.close()
  }

  private fun openai(block: Comp1337Settings.State.() -> Unit) = config {
    endpoint = server.endpoint
    timeoutMs = PATIENT_MS
    block()
  }

  private fun prompt(body: String): String =
    JsonParser.parseString(body).asJsonObject.get("prompt").asString

  @Test
  fun openaiRoundTrip() {
    server.reply = """{"choices":[{"text":"a + b"}]}"""
    assertEquals("a + b", client.complete(ps, openai {})?.text)
    val seen = server.requests.single()
    assertEquals("POST", seen.method)
    assertEquals("/v1/completions", seen.path)
    assertEquals("application/json", seen.contentType)
    assertNull(seen.authorization)
    assertEquals(
      "<|fim_prefix|>P<|fim_suffix|>S<|fim_middle|>",
      prompt(seen.body),
    )
  }

  @Test
  fun anApiKeyIsSentAsABearerToken() {
    server.reply = """{"content":"x"}"""
    val c = openai { backend = "llamacpp" }
      .withManagedEndpoint(server.url(""), "s3cret", 1_000)
    assertEquals("x", client.complete(ps, c)?.text)
    assertEquals("Bearer s3cret", server.requests.single().authorization)
  }

  @Test
  fun llamacppRoundTrip() {
    server.reply = """{"content":"x"}"""
    val text = client.complete(ps, openai { backend = "llamacpp" })
    assertEquals("x", text?.text)
    val seen = server.requests.single()
    assertEquals("/v1/infill", seen.path)
    val body = JsonParser.parseString(seen.body).asJsonObject
    assertEquals("P", body.get("input_prefix").asString)
  }

  @Test
  fun every2xxIsSuccess() {
    server.reply = """{"choices":[{"text":"ok"}]}"""
    for (status in listOf(200, 201, 299)) {
      server.status = status
      assertEquals("ok", client.complete(ps, openai {})?.text)
    }
  }

  @Test
  fun non2xxIsAFailureWithTheBody() {
    server.reply = "{\"error\":\n \"model not loaded\"}"
    for (status in listOf(300, 404, 500)) {
      server.status = status
      val e = assertFailsWith<Comp1337Exception> {
        client.complete(ps, openai {})
      }
      assertEquals(
        "HTTP $status from ${server.endpoint}/completions: " +
          "{\"error\": \"model not loaded\"}",
        e.reason,
      )
    }
  }

  @Test
  fun malformedBodyIsAFailure() {
    server.reply = """{"choices":[]}"""
    val e = assertFailsWith<Comp1337Exception> {
      client.complete(ps, openai {})
    }
    assertEquals(
      """Unexpected openai response shape: {"choices":[]}""",
      e.reason,
    )
  }

  @Test
  fun unreachableServerIsAFailure() {
    val dead = openai {}
    server.close()
    val e = assertFailsWith<Comp1337Exception> {
      client.complete(ps, dead)
    }
    assertTrue(
      e.reason.startsWith(
        "Cannot reach ${server.endpoint}/completions: java.net."
      ),
      e.reason,
    )
    assertIs<IOException>(e.cause)
  }

  @Test
  fun aClosedClientRefusesFurtherRequests() {
    server.reply = """{"choices":[{"text":"ok"}]}"""
    assertEquals("ok", client.complete(ps, openai {})?.text)
    client.close()
    val e = assertFailsWith<Comp1337Exception> {
      client.complete(ps, openai {})
    }
    assertTrue(e.reason.startsWith("Cannot reach "), e.reason)
    assertEquals(1, server.requests.size)
  }

  @Test
  fun slowServerTimesOutToNull() {
    // No answer comes before the test is over, so only the time limit
    // can end the request.
    server.hold = true
    assertNull(client.complete(ps, openai { timeoutMs = 100 }))
  }

  @Test
  fun interruptAbandonsTheRequestPromptly() {
    // No answer comes before the test is over, and the time limit is
    // a minute, so only the interrupt can end the request.
    server.hold = true
    val outcome = AtomicReference<Throwable?>()
    val worker = thread {
      try {
        client.complete(ps, openai {})
      } catch (t: Throwable) {
        outcome.set(t)
      }
    }
    while (server.requests.isEmpty()) Thread.sleep(5)
    worker.interrupt()
    worker.join()
    assertIs<InterruptedException>(outcome.get())
  }

  @Test
  fun warmupRunsOnceWithItsOwnTimeout() {
    server.reply = """{"choices":[{"text":"x"}]}"""
    // The answer comes later than the 100 ms of the settings, which
    // the warmup must not go by, and long before its own minute.
    server.delayMs = 300
    val c = openai { timeoutMs = 100 }
    assertTrue(client.warmupOnce(warm, c))
    assertFalse(client.warmupOnce(warm, c))
    val seen = server.requests.single()
    assertEquals(
      "<|fim_prefix|>def warmup(<|fim_suffix|>):\n  pass\n<|fim_middle|>",
      prompt(seen.body),
    )
  }

  @Test
  fun rearmingAllowsAnotherWarmup() {
    server.reply = """{"choices":[{"text":"x"}]}"""
    val c = openai {}
    assertTrue(client.warmupOnce(warm, c))
    assertFalse(client.warmupOnce(warm, c))
    client.rearm()
    assertTrue(client.warmupOnce(warm, c))
    assertFalse(client.warmupOnce(warm, c))
    assertEquals(2, server.requests.size)
  }

  @Test
  fun warmupTimeoutIsAFailureAndIsNotRetried() {
    val impatient = ModelClient(100)
    server.hold = true
    val c = openai {}
    val e = assertFailsWith<Comp1337Exception> {
      impatient.warmupOnce(warm, c)
    }
    assertEquals(
      "Warmup got no answer within 100 ms from ${server.endpoint}",
      e.reason,
    )
    assertFalse(impatient.warmupOnce(warm, c))
    // Not asked again. Whether the first request had reached the
    // server when its time ran out is not for this test to say.
    assertTrue(server.requests.size <= 1, "${server.requests.size}")
  }

  @Test
  fun warmupFailurePropagates() {
    server.status = 503
    val e = assertFailsWith<Comp1337Exception> {
      client.warmupOnce(warm, openai {})
    }
    assertTrue(e.reason.startsWith("HTTP 503 from "), e.reason)
  }

  @Test
  fun aRefusedExternalRequestPointsAtTheTokenSetting() {
    server.status = 401
    server.reply = "Invalid API Key"
    val hint = ". Set the token it expects under Settings | Tools | " +
      "comp1337 | External server | API token"
    val external = assertFailsWith<Comp1337Exception> {
      client.complete(ps, openai { mode = "external" })
    }
    assertEquals(
      "HTTP 401 from ${server.endpoint}/completions: Invalid API Key" +
        hint,
      external.reason,
    )
    val managed = assertFailsWith<Comp1337Exception> {
      client.complete(ps, openai {})
    }
    assertTrue(managed.reason.endsWith(": Invalid API Key"), managed.reason)
    server.status = 403
    val forbidden = assertFailsWith<Comp1337Exception> {
      client.complete(ps, openai { mode = "external" })
    }
    assertTrue(
      forbidden.reason.endsWith(": Invalid API Key"),
      forbidden.reason,
    )
  }

  private companion object {
    /** A time limit that never runs out on a server on this machine. */
    const val PATIENT_MS = 60_000
  }
}
