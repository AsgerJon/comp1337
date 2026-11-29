package com.asgerjon.comp1337

/** HTTP dialect spoken by the local model server. */
enum class Backend(val id: String, val label: String) {
  OPENAI("openai", "openai: LM Studio / Ollama, POST /completions"),
  LLAMACPP("llamacpp", "llamacpp: llama-server, POST /infill");

  companion object {
    val ids: List<String> = entries.map { it.id }

    /** Resolves a persisted id, raising on anything unknown. */
    fun fromId(id: String): Backend =
      entries.firstOrNull { it.id == id }
        ?: throw Comp1337Exception(
          "Unknown backend '$id'; expected one of $ids"
        )
  }
}
