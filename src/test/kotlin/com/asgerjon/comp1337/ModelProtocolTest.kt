package com.asgerjon.comp1337

import com.google.gson.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class ModelProtocolTest {
  private val plain = Prompt("P", "S", "a.py", listOf())
  private val taught = Prompt("P", "S", "mod.kt", listOf("E1", "E2"))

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
        "temperature",
        "cache_prompt",
        "stop",
      ),
      body.keySet(),
    )
    assertEquals("P", body.get("input_prefix").asString)
    assertEquals("S", body.get("input_suffix").asString)
    assertEquals(9, body.get("n_predict").asInt)
    assertEquals(0.0, body.get("temperature").asDouble)
    assertEquals(true, body.get("cache_prompt").asBoolean)
    assertEquals(listOf("\n\n\n"), stops(body))
  }

  @Test
  fun qwenPromptsShowExamplesAsRepositoryFiles() {
    assertEquals(
      "<|repo_name|>kept_suggestions\n" +
        "<|file_sep|>kept_1.kt\nE1\n" +
        "<|file_sep|>kept_2.kt\nE2\n" +
        "<|file_sep|>mod.kt\n" +
        "<|fim_prefix|>P<|fim_suffix|>S<|fim_middle|>",
      ModelProtocol.openaiPrompt(taught, FimTemplate.QWEN),
    )
    val noEnding = Prompt("P", "S", "Makefile", listOf("E"))
    assertEquals(
      "<|repo_name|>kept_suggestions\n<|file_sep|>kept_1\nE\n" +
        "<|file_sep|>Makefile\n" +
        "<|fim_prefix|>P<|fim_suffix|>S<|fim_middle|>",
      ModelProtocol.openaiPrompt(noEnding, FimTemplate.QWEN),
    )
    val body = ModelProtocol.body(taught, config { mode = "external" })
    assertEquals(
      ModelProtocol.openaiPrompt(taught, FimTemplate.QWEN),
      body.get("prompt").asString,
    )
  }

  @Test
  fun promptsWithoutExamplesOrQwenAreBare() {
    assertEquals(
      "<|fim_prefix|>P<|fim_suffix|>S<|fim_middle|>",
      ModelProtocol.openaiPrompt(plain, FimTemplate.QWEN),
    )
    for (t in FimTemplate.entries.filter { it != FimTemplate.QWEN }) {
      assertEquals(t.prompt("P", "S"), ModelProtocol.openaiPrompt(taught, t))
    }
  }

  @Test
  fun llamacppSendsExamplesAsExtraFiles() {
    val body = ModelProtocol.body(taught, config { backend = "llamacpp" })
    val extra = body.getAsJsonArray("input_extra").map { it.asJsonObject }
    assertEquals(listOf("kept_1.kt", "kept_2.kt"), extra.map {
      it.get("filename").asString
    })
    assertEquals(listOf("E1", "E2"), extra.map { it.get("text").asString })
    assertEquals(setOf("filename", "text"), extra[0].keySet())
    assertEquals("P", body.get("input_prefix").asString)
  }

  @Test
  fun parsesOpenaiText() {
    val json = """{"choices":[{"text":" a + b"},{"text":"no"}]}"""
    assertEquals(" a + b", ModelProtocol.parse(Backend.OPENAI, json))
  }

  @Test
  fun parsesLlamacppContent() {
    val json = """{"content":"x\ny","stop":true}"""
    assertEquals("x\ny", ModelProtocol.parse(Backend.LLAMACPP, json))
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
