package com.asgerjon.comp1337

/** Hands out a fresh secret for each managed llama-server start. */
fun interface KeySource {
  fun next(): String
}
