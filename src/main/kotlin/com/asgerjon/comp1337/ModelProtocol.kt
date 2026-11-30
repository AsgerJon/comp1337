package com.asgerjon.comp1337

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Pure request building and response parsing for both backends, kept
 * free of IO so it can be unit tested. Parsing raises
 * [Comp1337Exception] on any unexpected shape.
 */
object ModelProtocol {
  private const val PARAGRAPH_STOP = "\n\n\n"

  /** Path appended to the endpoint for [backend]. */
  fun path(backend: Backend): String = when (backend) {
    Backend.OPENAI -> "/completions"
    Backend.LLAMACPP -> "/infill"
  }

  /**
   * JSON request body for [prompt]. The history library goes in as files
   * of a repository, the format Qwen2.5-Coder was trained on: llama-server
   * builds that prompt itself from `input_extra`, and for the openai
   * backend it is written out for the Qwen template. Other templates
   * have no such format and are sent without it.
   *
   * llama-server also gets half the request timeout as
   * `t_max_predict_ms`: once generation has run that long and finished a
   * line, it stops and returns what it has, so a slow answer still yields
   * the current line instead of a timeout. Other servers have no such
   * limit; there the timeout simply applies.
   */
  fun body(prompt: Prompt, config: CompletionConfig): JsonObject =
    when (config.backend) {
      Backend.OPENAI -> JsonObject().apply {
        addProperty("model", config.model)
        addProperty("prompt", openaiPrompt(prompt, config.fimTemplate))
        addProperty("max_tokens", config.maxTokens)
        addProperty("temperature", 0.0)
        addProperty("stream", false)
        add("stop", stops(config.fimTemplate.stop + PARAGRAPH_STOP))
      }
      Backend.LLAMACPP -> JsonObject().apply {
        addProperty("input_prefix", prompt.prefix)
        addProperty("input_suffix", prompt.suffix)
        if (prompt.history.isNotEmpty()) {
          add("input_extra", extraFiles(prompt.history))
        }
        addProperty("n_predict", config.maxTokens)
        addProperty("t_max_predict_ms", config.timeoutMs / 2)
        addProperty("temperature", 0.0)
        addProperty("cache_prompt", true)
        add("stop", stops(listOf(PARAGRAPH_STOP)))
      }
    }

  /** The raw prompt for [template], with history where it has a form. */
  fun openaiPrompt(prompt: Prompt, template: FimTemplate): String {
    val fim = template.prompt(prompt.prefix, prompt.suffix)
    if (template != FimTemplate.QWEN || prompt.history.isEmpty()) return fim
    val files = StringBuilder("<|repo_name|>history")
    for (file in prompt.history) {
      files.append("\n<|file_sep|>${file.name}\n${file.text}")
    }
    files.append("\n<|file_sep|>current\n$fim")
    return files.toString()
  }

  private fun extraFiles(history: List<HistoryFile>): JsonArray {
    val files = JsonArray()
    for (file in history) {
      files.add(
        JsonObject().apply {
          addProperty("filename", file.name)
          addProperty("text", file.text)
        }
      )
    }
    return files
  }

  /**
   * Extracts the generated text from a successful response body, and
   * whether it hit the token limit: `finish_reason: "length"` for the
   * openai dialect, `stop_type: "limit"` for llama-server's `/infill`.
   */
  fun parse(backend: Backend, json: String): Completion {
    val root = try {
      JsonParser.parseString(json)
    } catch (e: Exception) {
      throw Comp1337Exception(
        "Model server returned invalid JSON: ${snippet(json)}",
        e,
      )
    }
    val completion = when (backend) {
      Backend.OPENAI -> {
        val choices = obj(root)?.get("choices")
        val first = obj((choices as? JsonArray)?.firstOrNull())
        completion(first, "text", "finish_reason", "length")
      }
      Backend.LLAMACPP ->
        completion(obj(root), "content", "stop_type", "limit")
    }
    return completion ?: throw Comp1337Exception(
      "Unexpected ${backend.id} response shape: ${snippet(json)}"
    )
  }

  private fun completion(
    holder: JsonObject?,
    textKey: String,
    stopKey: String,
    limit: String,
  ): Completion? {
    val found = holder ?: return null
    val text = string(found.get(textKey)) ?: return null
    return Completion(text, string(found.get(stopKey)) == limit)
  }

  /** Shortens a response body for inclusion in an error message. */
  fun snippet(body: String): String {
    val flat = body.replace(Regex("\\s+"), " ").trim()
    return if (flat.length <= 300) flat else flat.take(300) + "..."
  }

  private fun stops(values: List<String>): JsonArray =
    JsonArray().apply { values.forEach { add(it) } }

  private fun obj(e: JsonElement?): JsonObject? =
    if (e != null && e.isJsonObject) e.asJsonObject else null

  private fun string(e: JsonElement?): String? =
    if (e != null && e.isJsonPrimitive && e.asJsonPrimitive.isString) {
      e.asString
    } else {
      null
    }
}
