package com.asgerjon.comp1337

/**
 * Fill-in-the-middle prompt format for the `openai` backend. The
 * `llamacpp` backend ignores this, since llama-server builds the FIM
 * prompt from the model's own metadata.
 */
enum class FimTemplate(
  val id: String,
  val label: String,
  val stop: List<String>,
  private val render: (String, String) -> String,
) {
  QWEN(
    "qwen",
    "Qwen2.5-Coder / Qwen3-Coder",
    listOf("<|endoftext|>", "<|file_sep|>", "<|fim_prefix|>"),
    { p, s -> "<|fim_prefix|>$p<|fim_suffix|>$s<|fim_middle|>" },
  ),
  STARCODER2(
    "starcoder2",
    "StarCoder2",
    listOf("<|endoftext|>", "<file_sep>", "<fim_prefix>"),
    { p, s -> "<fim_prefix>$p<fim_suffix>$s<fim_middle>" },
  ),
  CODELLAMA(
    "codellama",
    "Code Llama",
    listOf("<EOT>", "<PRE>", "<SUF>"),
    { p, s -> "<PRE> $p <SUF>$s <MID>" },
  ),
  DEEPSEEK(
    "deepseek",
    "DeepSeek-Coder",
    listOf("<｜end▁of▁sentence｜>", "<|EOT|>", "<｜fim▁begin｜>"),
    { p, s -> "<｜fim▁begin｜>$p<｜fim▁hole｜>$s<｜fim▁end｜>" },
  ),
  CODESTRAL(
    "codestral",
    "Codestral",
    listOf("[PREFIX]", "[SUFFIX]", "</s>"),
    { p, s -> "[SUFFIX]$s[PREFIX]$p" },
  );

  /** Builds the raw completion prompt for the text around the caret. */
  fun prompt(prefix: String, suffix: String): String = render(prefix, suffix)

  companion object {
    val ids: List<String> = entries.map { it.id }

    /** Resolves a persisted id, raising on anything unknown. */
    fun fromId(id: String): FimTemplate =
      entries.firstOrNull { it.id == id }
        ?: throw Comp1337Exception(
          "Unknown FIM template '$id'; expected one of $ids"
        )
  }
}
