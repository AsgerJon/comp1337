package com.asgerjon.comp1337

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TokenCacheTest {
  private var stored: String? = null
  private var loads = 0
  private val saves = mutableListOf<String?>()

  private val cache = TokenCache(
    object : TokenStore {
      override fun load(): String? {
        loads++
        return stored
      }

      override fun save(token: String?) {
        saves += token
        stored = token
      }
    }
  )

  @Test
  fun theStoreIsReadOnceAndNoTokenReadsAsEmpty() {
    assertEquals("", cache.get())
    stored = "later"
    assertEquals("", cache.get())
    assertEquals(1, loads)
  }

  @Test
  fun aStoredTokenIsReturned() {
    stored = "abc"
    assertEquals("abc", cache.get())
    assertEquals("abc", cache.get())
    assertEquals(1, loads)
  }

  @Test
  fun settingStoresAndCachesAndEmptyRemoves() {
    cache.set("t1")
    assertEquals("t1", cache.get())
    assertEquals(0, loads)
    cache.set("")
    assertEquals("", cache.get())
    assertEquals(listOf("t1", null), saves)
  }

  @Test
  fun anUnsendableTokenIsRefusedUnstored() {
    assertFailsWith<Comp1337Exception> { cache.set("has space") }
    assertTrue(saves.isEmpty())
    assertEquals("", cache.get())
  }
}
