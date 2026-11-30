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
   * JSON request body for [prompt]. Kept-suggestion examples go in as
   * the files of a repository, the format Qwen2.5-Coder was trained on:
   * llama-server builds that prompt itself from `input_extra`, and for
   * the openai backend it is written out for the Qwen template. Other
   * templates have no such format, so they are sent without examples.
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
        if (prompt.examples.isNotEmpty()) {
          add("input_extra", extraFiles(prompt))
        }
        addProperty("n_predict", config.maxTokens)
        addProperty("temperature", 0.0)
        addProperty("cache_prompt", true)
        add("stop", stops(listOf(PARAGRAPH_STOP)))
      }
    }

  /** The raw prompt for [template], with examples where it has a form. */
  fun openaiPrompt(prompt: Prompt, template: FimTemplate): String {
    val fim = template.prompt(prompt.prefix, prompt.suffix)
    if (template != FimTemplate.QWEN || prompt.examples.isEmpty()) return fim
    val ending = ending(prompt.fileName)
    val files = StringBuilder("<|repo_name|>kept_suggestions")
    for ((index, example) in prompt.examples.withIndex()) {
      files.append("\n<|file_sep|>kept_${index + 1}$ending\n$example")
    }
    files.append("\n<|file_sep|>${prompt.fileName}\n$fim")
    return files.toString()
  }

  private fun extraFiles(prompt: Prompt): JsonArray {
    val ending = ending(prompt.fileName)
    val files = JsonArray()
    for ((index, example) in prompt.examples.withIndex()) {
      files.add(
        JsonObject().apply {
          addProperty("filename", "kept_${index + 1}$ending")
          addProperty("text", example)
        }
      )
    }
    return files
  }

  /** The extension of [fileName] with its dot, or "" if it has none. */
  private fun ending(fileName: String): String {
    val extension = fileName.substringAfterLast('.', "")
    return if (extension.isEmpty()) "" else ".$extension"
  }

  /** Extracts the generated text from a successful response body. */
  fun parse(backend: Backend, json: String): String {
    val root = try {
      JsonParser.parseString(json)
    } catch (e: Exception) {
      throw Comp1337Exception(
        "Model server returned invalid JSON: ${snippet(json)}",
        e,
      )
    }
    val text = when (backend) {
      Backend.OPENAI -> {
        val choices = obj(root)?.get("choices")
        val first = (choices as? JsonArray)?.firstOrNull()
        string(obj(first)?.get("text"))
      }
      Backend.LLAMACPP -> string(obj(root)?.get("content"))
    }
    return text ?: throw Comp1337Exception(
      "Unexpected ${backend.id} response shape: ${snippet(json)}"
    )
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
