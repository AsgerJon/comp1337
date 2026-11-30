package com.asgerjon.comp1337

import com.google.gson.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ModelProtocolTest {
  private val plain = Prompt("P", "S")

  private fun stops(body: JsonObject): List<String> =
    body.getAsJsonArray("stop").map { it.asString }

  @Test
  fun paths() {
    assertEquals("/completions", ModelProtocol.path(Backend.OPENAI))
    assertEquals("/infill", ModelProtocol.path(Backend.LLAMACPP))
  }

  @Test
  fun openaiBody() {
    val c = config {
      model = "m1"
      maxTokens = 7
      fimTemplate = "starcoder2"
    }
    val body = ModelProtocol.body(plain, c)
    assertEquals(
      setOf(
        "model",
        "prompt",
        "max_tokens",
        "temperature",
        "stream",
        "stop",
      ),
      body.keySet(),
    )
    assertEquals("m1", body.get("model").asString)
    assertEquals(
      "<fim_prefix>P<fim_suffix>S<fim_middle>",
      body.get("prompt").asString,
    )
    assertEquals(7, body.get("max_tokens").asInt)
    assertEquals(0.0, body.get("temperature").asDouble)
    assertEquals(false, body.get("stream").asBoolean)
    assertEquals(
      listOf("<|endoftext|>", "<file_sep>", "<fim_prefix>", "\n\n\n"),
      stops(body),
    )
  }

  @Test
  fun llamacppBody() {
    val c = config {
      backend = "llamacpp"
      maxTokens = 9
    }
    val body = ModelProtocol.body(plain, c)
    assertEquals(
      setOf(
        "input_prefix",
        "input_suffix",
        "n_predict",
        "t_max_predict_ms",
        "temperature",
        "cache_prompt",
        "stop",
      ),
      body.keySet(),
    )
    assertEquals("P", body.get("input_prefix").asString)
    assertEquals("S", body.get("input_suffix").asString)
    assertEquals(9, body.get("n_predict").asInt)
    assertEquals(750, body.get("t_max_predict_ms").asInt)
    val odd = ModelProtocol.body(plain, config {
      backend = "llamacpp"
      timeoutMs = 1001
    })
    assertEquals(500, odd.get("t_max_predict_ms").asInt)
    assertEquals(0.0, body.get("temperature").asDouble)
    assertEquals(true, body.get("cache_prompt").asBoolean)
    assertEquals(listOf("\n\n\n"), stops(body))
  }

  @Test
  fun parsesOpenaiText() {
    val json = """{"choices":[{"text":" a + b"},{"text":"no"}]}"""
    val c = ModelProtocol.parse(Backend.OPENAI, json)
    assertEquals(" a + b", c.text)
    assertFalse(c.truncated)
  }

  @Test
  fun parsesLlamacppContent() {
    val json = """{"content":"x\ny","stop":true}"""
    val c = ModelProtocol.parse(Backend.LLAMACPP, json)
    assertEquals("x\ny", c.text)
    assertFalse(c.truncated)
  }

  @Test
  fun tokenLimitStopsAreFlagged() {
    fun openai(reason: String) = ModelProtocol.parse(
      Backend.OPENAI,
      """{"choices":[{"text":"t","finish_reason":$reason}]}""",
    ).truncated
    assertTrue(openai("\"length\""))
    assertFalse(openai("\"stop\""))
    assertFalse(openai("null"))
    fun llama(type: String) = ModelProtocol.parse(
      Backend.LLAMACPP,
      """{"content":"t","stop_type":$type}""",
    ).truncated
    assertTrue(llama("\"limit\""))
    assertFalse(llama("\"eos\""))
    assertFalse(llama("\"length\""))
    assertFalse(llama("3"))
    assertFalse(
      ModelProtocol.parse(
        Backend.OPENAI,
        """{"choices":[{"text":"t","stop_type":"limit"}]}""",
      ).truncated
    )
  }

  @Test
  fun invalidJsonIsReported() {
    val e = assertFailsWith<Comp1337Exception> {
      ModelProtocol.parse(Backend.OPENAI, "{\n  broken")
    }
    assertEquals(
      "Model server returned invalid JSON: { broken",
      e.reason,
    )
    assertIs<Exception>(e.cause)
  }

  @Test
  fun unexpectedOpenaiShapesAreReported() {
    val bad = listOf(
      """[]""",
      """"text"""",
      """{}""",
      """{"choices":{}}""",
      """{"choices":[]}""",
      """{"choices":["text"]}""",
      """{"choices":[{}]}""",
      """{"choices":[{"text":null}]}""",
      """{"choices":[{"text":3}]}""",
      """{"choices":[{"text":{}}]}""",
      """{"content":"x"}""",
    )
    for (json in bad) {
      val e = assertFailsWith<Comp1337Exception>(json) {
        ModelProtocol.parse(Backend.OPENAI, json)
      }
      assertEquals("Unexpected openai response shape: $json", e.reason)
    }
  }

  @Test
  fun unexpectedLlamacppShapesAreReported() {
    val bad = listOf(
      """[]""",
      """{}""",
      """{"content":false}""",
      """{"choices":[{"text":"x"}]}""",
    )
    for (json in bad) {
      val e = assertFailsWith<Comp1337Exception>(json) {
        ModelProtocol.parse(Backend.LLAMACPP, json)
      }
      assertEquals("Unexpected llamacpp response shape: $json", e.reason)
    }
  }

  @Test
  fun snippetFlattensWhitespaceAndCapsLength() {
    assertEquals("a b c", ModelProtocol.snippet("  a \n\t b\r\nc  "))
    val exact = "x".repeat(300)
    assertEquals(exact, ModelProtocol.snippet(exact))
    val long = "y".repeat(301)
    assertEquals("y".repeat(300) + "...", ModelProtocol.snippet(long))
  }
}
