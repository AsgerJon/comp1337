package com.asgerjon.comp1337

private const val HF = "https://huggingface.co/ggml-org/"

/**
 * Base (FIM-capable) GGUF models for managed mode, pinned to exact
 * Hugging Face revisions, with the context llama-server gives each:
 * the models' full 32k, except 16k for 7B and 14B, whose caches would
 * not fit next to their weights on common GPUs. All are Apache 2.0.
 * Qwen2.5-Coder 3B is left out on purpose: it ships under a
 * research-only license.
 */
enum class ManagedModel(
  val id: String,
  val title: String,
  val hint: String,
  val contextTokens: Int,
  val artifact: Artifact,
) {
  QWEN_0_5B(
    "qwen2.5-coder-0.5b",
    "Qwen2.5-Coder 0.5B",
    "fine on CPU",
    32_768,
    Artifact(
      HF + "Qwen2.5-Coder-0.5B-Q8_0-GGUF/resolve/" +
        "5788aee90e725673490be18f553d234feaa8303d/" +
        "qwen2.5-coder-0.5b-q8_0.gguf",
      "qwen2.5-coder-0.5b-q8_0.gguf",
      531_068_128,
      "d0f8cd6c49bab52a0abdbe47948518b1f4d9b1a8a2a6825099cea31cea10ac56",
    ),
  ),
  QWEN_1_5B(
    "qwen2.5-coder-1.5b",
    "Qwen2.5-Coder 1.5B",
    "default, about 3 GB VRAM",
    32_768,
    Artifact(
      HF + "Qwen2.5-Coder-1.5B-Q8_0-GGUF/resolve/" +
        "8be1b8a895a84beea772817caaa71eba6b6e0d07/" +
        "qwen2.5-coder-1.5b-q8_0.gguf",
      "qwen2.5-coder-1.5b-q8_0.gguf",
      1_646_573_056,
      "29871c94d15727a6e243f79a37113d4ae625a6215b5e800bf41a23af2da32832",
    ),
  ),
  QWEN_7B(
    "qwen2.5-coder-7b",
    "Qwen2.5-Coder 7B",
    "needs about 10 GB VRAM",
    16_384,
    Artifact(
      HF + "Qwen2.5-Coder-7B-Q8_0-GGUF/resolve/" +
        "bca77e0a8c88fc224882bcc404170c3ef17efacc/" +
        "qwen2.5-coder-7b-q8_0.gguf",
      "qwen2.5-coder-7b-q8_0.gguf",
      8_098_525_600,
      "0ef48dc94a3c551a6736ac2601de38413dc9aa9318534b16e8baee08290a4aaf",
    ),
  ),
  QWEN_14B(
    "qwen2.5-coder-14b",
    "Qwen2.5-Coder 14B",
    "needs about 20 GB VRAM",
    16_384,
    Artifact(
      HF + "Qwen2.5-Coder-14B-Q8_0-GGUF/resolve/" +
        "ce12967dd30ed25e6d25a8c80422be7d30b672f3/" +
        "qwen2.5-coder-14b-q8_0.gguf",
      "qwen2.5-coder-14b-q8_0.gguf",
      15_701_597_984,
      "7101956845544551cb590b7dee3eaa4da7175d19fd60ff1a67ece0163a309b24",
    ),
  );

  /** The download's size as people read it, such as "1.6 GB". */
  val size: String get() = ByteSize.text(artifact.size)

  /** Name, size and hint in one line, for messages. */
  val label: String get() = "$title, $size ($hint)"

  companion object {
    val ids: List<String> = entries.map { it.id }

    /** Resolves a persisted id, raising on anything unknown. */
    fun fromId(id: String): ManagedModel =
      entries.firstOrNull { it.id == id }
        ?: throw Comp1337Exception(
          "Unknown managed model '$id'; expected one of $ids"
        )
  }
}
