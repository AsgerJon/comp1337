package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class FimTemplateTest {
  @Test
  fun promptsPlacePrefixAndSuffixCorrectly() {
    assertEquals(
      "<|fim_prefix|>P<|fim_suffix|>S<|fim_middle|>",
      FimTemplate.QWEN.prompt("P", "S"),
    )
    assertEquals(
      "<fim_prefix>P<fim_suffix>S<fim_middle>",
      FimTemplate.STARCODER2.prompt("P", "S"),
    )
    assertEquals(
      "<PRE> P <SUF>S <MID>",
      FimTemplate.CODELLAMA.prompt("P", "S"),
    )
    assertEquals(
      "<｜fim▁begin｜>P<｜fim▁hole｜>S<｜fim▁end｜>",
      FimTemplate.DEEPSEEK.prompt("P", "S"),
    )
    assertEquals(
      "[SUFFIX]S[PREFIX]P",
      FimTemplate.CODESTRAL.prompt("P", "S"),
    )
  }

  @Test
  fun stopSequences() {
    assertEquals(
      listOf("<|endoftext|>", "<|file_sep|>", "<|fim_prefix|>"),
      FimTemplate.QWEN.stop,
    )
    assertEquals(
      listOf("<|endoftext|>", "<file_sep>", "<fim_prefix>"),
      FimTemplate.STARCODER2.stop,
    )
    assertEquals(
      listOf("<EOT>", "<PRE>", "<SUF>"),
      FimTemplate.CODELLAMA.stop,
    )
    assertEquals(
      listOf("<｜end▁of▁sentence｜>", "<|EOT|>", "<｜fim▁begin｜>"),
      FimTemplate.DEEPSEEK.stop,
    )
    assertEquals(
      listOf("[PREFIX]", "[SUFFIX]", "</s>"),
      FimTemplate.CODESTRAL.stop,
    )
  }

  @Test
  fun idsAndLabels() {
    assertEquals(
      listOf("qwen", "starcoder2", "codellama", "deepseek", "codestral"),
      FimTemplate.ids,
    )
    assertEquals(
      listOf(
        "Qwen2.5-Coder / Qwen3-Coder",
        "StarCoder2",
        "Code Llama",
        "DeepSeek-Coder",
        "Codestral",
      ),
      FimTemplate.entries.map { it.label },
    )
  }

  @Test
  fun fromIdResolvesEveryEntry() {
    for (template in FimTemplate.entries) {
      assertSame(template, FimTemplate.fromId(template.id))
    }
  }

  @Test
  fun fromIdRejectsUnknown() {
    val e = assertFailsWith<Comp1337Exception> {
      FimTemplate.fromId("QWEN")
    }
    assertEquals(
      "Unknown FIM template 'QWEN'; expected one of " +
        "[qwen, starcoder2, codellama, deepseek, codestral]",
      e.reason,
    )
  }
}
