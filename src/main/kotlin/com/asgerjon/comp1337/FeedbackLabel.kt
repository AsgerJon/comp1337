package com.asgerjon.comp1337

/** How the user answered an accepted suggestion. */
enum class FeedbackLabel(val id: String) {
  /** Accepted and still exactly as inserted after the keep time. */
  ACCEPTED("accepted"),

  /** Accepted, then undone with Undo. */
  UNDONE("undone");

  companion object {
    /** Resolves a stored id, or null for anything else. */
    fun fromId(id: String): FeedbackLabel? =
      entries.firstOrNull { it.id == id }
  }
}
