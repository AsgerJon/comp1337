package com.asgerjon.comp1337

/**
 * What a completion request is built from: the text around the caret,
 * and the [history] library of accepted suggestions that goes before it.
 */
class Prompt(
  val prefix: String,
  val suffix: String,
  val history: List<HistoryFile>,
)
