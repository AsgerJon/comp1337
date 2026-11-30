package com.asgerjon.comp1337

/**
 * An accepted suggestion waiting until [dueMs] to be judged. [stood]
 * reads what is there now, or null once the document is gone.
 */
class PendingStyle(
  val offered: String,
  val before: String,
  val after: String,
  val file: String,
  val model: String,
  val dueMs: Long,
  val stood: () -> String?,
)
