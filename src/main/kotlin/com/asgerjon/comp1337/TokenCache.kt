package com.asgerjon.comp1337

/**
 * The external server's API token, read from [store] once and then kept
 * in memory. Both methods may block on the store (the system keychain),
 * so neither may run on the UI thread. One at a time: a read that
 * began before a new token was set cannot put the old one back.
 */
class TokenCache(private val store: TokenStore) {
  @Volatile
  private var cached: String? = null

  /** The token, or "" for none. */
  @Synchronized
  fun get(): String {
    val known = cached
    if (known != null) return known
    val loaded = store.load() ?: ""
    cached = loaded
    return loaded
  }

  /**
   * Stores [token], where "" removes it. Raises [Comp1337Exception]
   * without storing anything if it could not be sent.
   */
  @Synchronized
  fun set(token: String) {
    CompletionConfig.apiKeyProblem(token)?.let {
      throw Comp1337Exception(it)
    }
    store.save(token.ifEmpty { null })
    cached = token
  }
}
