package com.asgerjon.comp1337

/**
 * An accepted suggestion waiting until [dueMs] to be checked. [current]
 * reads what stands where it was inserted, or null once that is gone.
 */
class PendingFeedback(
  val suggestion: String,
  val before: String,
  val after: String,
  val file: String,
  val model: String,
  val dueMs: Long,
  val current: () -> String?,
)
