package com.asgerjon.comp1337

/**
 * How the user answered an accepted suggestion: the [id] stored in the
 * history and the word [shown] for it in the settings.
 */
enum class FeedbackLabel(val id: String, val shown: String) {
  /** Accepted and still exactly as inserted after the keep time. */
  ACCEPTED("accepted", "Kept"),

  /** Accepted, then undone with Undo. */
  UNDONE("undone", "Undone");

  companion object {
    /** Resolves a stored id, or null for anything else. */
    fun fromId(id: String): FeedbackLabel? =
      entries.firstOrNull { it.id == id }
  }
}
