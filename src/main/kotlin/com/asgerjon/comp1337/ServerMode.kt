package com.asgerjon.comp1337

/** Who runs the model server. */
enum class ServerMode(val id: String, val label: String) {
  MANAGED("managed", "managed: comp1337 downloads and runs llama-server"),
  EXTERNAL("external", "external: your own LM Studio / Ollama / server");

  companion object {
    val ids: List<String> = entries.map { it.id }

    /** Resolves a persisted id, raising on anything unknown. */
    fun fromId(id: String): ServerMode =
      entries.firstOrNull { it.id == id }
        ?: throw Comp1337Exception(
          "Unknown server mode '$id'; expected one of $ids"
        )
  }
}
