package com.asgerjon.comp1337

/** Decides whether an accepted suggestion was kept. */
object StyleJudge {
  /** At least this alike to what was offered counts as kept. */
  const val KEPT_LIKENESS: Double = 0.5

  /** Kept when [stood] is not blank and like enough to [offered]. */
  fun outcome(offered: String, stood: String): StyleOutcome {
    if (stood.isBlank()) return StyleOutcome.ERASED
    val alike = Likeness.ratio(offered, stood) >= KEPT_LIKENESS
    return if (alike) StyleOutcome.KEPT else StyleOutcome.ERASED
  }
}
