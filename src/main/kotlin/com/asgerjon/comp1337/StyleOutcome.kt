package com.asgerjon.comp1337

/** What became of an accepted suggestion once it was judged. */
enum class StyleOutcome(val id: String) {
  /** Still there, as offered or changed a little. */
  KEPT("kept"),

  /** Undone, deleted, or rewritten past recognition. */
  ERASED("erased");

  companion object {
    /** Resolves a stored id, or null for anything else. */
    fun fromId(id: String): StyleOutcome? =
      entries.firstOrNull { it.id == id }
  }
}
