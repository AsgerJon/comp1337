package com.asgerjon.comp1337

/** Who runs the model server. */
enum class ServerMode(val id: String, val label: String) {
  MANAGED("managed", "managed: comp1337 downloads and runs llama-server"),
  EXTERNAL(
    "external",
    "external (advanced): your own LM Studio / Ollama / llama-server",
  );

  companion object {
    val ids: List<String> = entries.map { it.id }

    /** Where external mode's setup is explained, step by step. */
    const val EXTERNAL_GUIDE: String =
      "https://github.com/AsgerJon/comp1337#external-mode"

    /** Resolves a persisted id, raising on anything unknown. */
    fun fromId(id: String): ServerMode =
      entries.firstOrNull { it.id == id }
        ?: throw Comp1337Exception(
          "Unknown server mode '$id'; expected one of $ids"
        )
  }
}
