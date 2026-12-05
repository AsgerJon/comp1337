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
    assertNull(e.fix)
    val bare = Comp1337Exception("bare")
    assertEquals("bare", bare.reason)
    assertEquals("bare", bare.message)
    assertNull(bare.cause)
    assertNull(bare.fix)
    val fixable = Comp1337Exception("f", cause, Fix.INSTALL_MANAGED)
    assertSame(cause, fixable.cause)
    assertSame(Fix.INSTALL_MANAGED, fixable.fix)
  }

  @Test
  fun noticeCarriesItsFields() {
    val n = Notice("m", true, Fix.INSTALL_MANAGED)
    assertEquals("m", n.message)
    assertTrue(n.isProblem)
    assertSame(Fix.INSTALL_MANAGED, n.fix)
    val plain = Notice("m", false, null)
    assertFalse(plain.isProblem)
    assertNull(plain.fix)
  }

  @Test
  fun settingsDefaults() {
    val s = Comp1337Settings.State()
    assertTrue(s.enabled)
    assertEquals("managed", s.mode)
    assertEquals("qwen2.5-coder-1.5b", s.managedModel)
    assertTrue(s.useGpu)
    assertTrue(s.recordFeedback)
    assertFalse(s.recordWords)
    assertTrue(s.useHistory)
    assertEquals(60_000, s.historyChars)
    assertEquals(30, s.keepSeconds)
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

  @Test
  fun secureKeysAreFresh256BitHex() {
    val a = SecureKeys.next()
    val b = SecureKeys.next()
    assertTrue(Regex("[0-9a-f]{64}").matches(a), a)
    assertTrue(a != b)
  }
}
