package com.asgerjon.comp1337

/** Hears every change of the [StatusBoard]. */
fun interface StatusListener {
  fun changed(status: Status)
}
