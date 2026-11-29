package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class BackendTest {
  @Test
  fun idsAndLabels() {
    assertEquals(listOf("openai", "llamacpp"), Backend.ids)
    assertEquals("openai", Backend.OPENAI.id)
    assertEquals("llamacpp", Backend.LLAMACPP.id)
    assertEquals(
      "openai: LM Studio / Ollama, POST /completions",
      Backend.OPENAI.label,
    )
    assertEquals(
      "llamacpp: llama-server, POST /infill",
      Backend.LLAMACPP.label,
    )
  }

  @Test
  fun fromIdResolvesEveryEntry() {
    assertSame(Backend.OPENAI, Backend.fromId("openai"))
    assertSame(Backend.LLAMACPP, Backend.fromId("llamacpp"))
  }

  @Test
  fun fromIdRejectsUnknownIdsIncludingCaseVariants() {
    val e = assertFailsWith<Comp1337Exception> { Backend.fromId("OpenAI") }
    assertEquals(
      "Unknown backend 'OpenAI'; expected one of [openai, llamacpp]",
      e.reason,
    )
  }
}
