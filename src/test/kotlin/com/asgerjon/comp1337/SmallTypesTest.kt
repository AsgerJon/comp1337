package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SmallTypesTest {
  @Test
  fun exceptionCarriesReasonAndCause() {
    val cause = IllegalStateException("inner")
    val e = Comp1337Exception("outer", cause)
    assertEquals("outer", e.reason)
    assertEquals("outer", e.message)
    assertSame(cause, e.cause)
    val bare = Comp1337Exception("bare")
    assertEquals("bare", bare.reason)
    assertEquals("bare", bare.message)
    assertNull(bare.cause)
  }

  @Test
  fun noticeCarriesItsFields() {
    val n = Notice("m", true)
    assertEquals("m", n.message)
    assertTrue(n.isProblem)
    assertFalse(Notice("m", false).isProblem)
  }

  @Test
  fun settingsDefaults() {
    val s = Comp1337Settings.State()
    assertTrue(s.enabled)
    assertEquals("openai", s.backend)
    assertEquals("http://127.0.0.1:1234/v1", s.endpoint)
    assertEquals("qwen2.5-coder-1.5b", s.model)
    assertEquals("qwen", s.fimTemplate)
    assertEquals(64, s.maxTokens)
    assertEquals(4000, s.prefixChars)
    assertEquals(1000, s.suffixChars)
    assertEquals(1500, s.timeoutMs)
    assertEquals(100, s.debounceMs)
  }

  @Test
  fun settingsServiceKeepsAndReplacesState() {
    val service = Comp1337Settings()
    val initial = service.state
    assertSame(initial, service.state)
    val loaded = Comp1337Settings.State().apply { model = "m" }
    service.loadState(loaded)
    assertSame(loaded, service.state)
    assertNotSame(initial, service.state)
  }
}
