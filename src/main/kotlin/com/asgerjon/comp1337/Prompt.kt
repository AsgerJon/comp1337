package com.asgerjon.comp1337

/**
 * Everything a completion request is built from: the text around the
 * caret, the name of the file being edited, and [examples] of earlier
 * suggestions the user kept (empty when style learning is off).
 */
class Prompt(
  val prefix: String,
  val suffix: String,
  val fileName: String,
  val examples: List<String>,
)
