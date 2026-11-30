package com.asgerjon.comp1337

/**
 * One training example: when, in which file, from which model, the
 * code [before] and [after] the [suggestion], and the [label] the user
 * gave it by keeping or undoing it.
 */
class FeedbackEntry(
  val time: String,
  val label: FeedbackLabel,
  val file: String,
  val model: String,
  val before: String,
  val suggestion: String,
  val after: String,
)
