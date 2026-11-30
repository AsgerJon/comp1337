package com.asgerjon.comp1337

/** Hands out a TCP port for the next server start. */
fun interface PortSource {
  fun next(): Int
}
