package com.asgerjon.comp1337

/**
 * One judged suggestion: when, in which file, from which model, the
 * code [before] and [after] it, what the model [offered], and what of it
 * was [kept] ("" when erased).
 */
class StyleEntry(
  val time: String,
  val outcome: StyleOutcome,
  val file: String,
  val model: String,
  val before: String,
  val offered: String,
  val kept: String,
  val after: String,
)
