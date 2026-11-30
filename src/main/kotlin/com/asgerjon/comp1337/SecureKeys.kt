package com.asgerjon.comp1337

import java.security.SecureRandom
import java.util.HexFormat

/** 256-bit keys from [SecureRandom], as 64 lowercase hex digits. */
object SecureKeys : KeySource {
  private val random = SecureRandom()

  override fun next(): String {
    val bytes = ByteArray(32)
    random.nextBytes(bytes)
    return HexFormat.of().formatHex(bytes)
  }
}
