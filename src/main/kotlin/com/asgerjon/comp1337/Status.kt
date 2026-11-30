package com.asgerjon.comp1337

/** One state of comp1337 and the detail behind it. */
class Status(val kind: StatusKind, val detail: String) {
  /** The status bar text: name and symbol. */
  val text: String get() = "comp1337 ${kind.symbol}"

  /** The status bar tooltip: what is going on and why. */
  val tooltip: String get() = "comp1337: ${kind.label}. $detail"
}
