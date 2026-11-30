package com.asgerjon.comp1337

/** Where the external server's API token is kept between sessions. */
interface TokenStore {
  /** The stored token, or null if there is none. */
  fun load(): String?

  /** Stores [token], or removes the stored one if it is null. */
  fun save(token: String?)
}
