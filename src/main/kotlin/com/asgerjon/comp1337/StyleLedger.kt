package com.asgerjon.comp1337

/**
 * Holds accepted suggestions until they are due, then judges each with
 * [StyleJudge] and records it in [memory]. Thread-safe.
 */
class StyleLedger(
  private val memory: StyleMemory,
  private val ticker: Ticker,
) {
  private val pending = mutableListOf<PendingStyle>()

  /**
   * Notes that `text[start, end)` was just inserted from a suggestion,
   * to be judged [keepMs] from now by reading [stood].
   */
  @Synchronized
  fun accepted(
    text: CharSequence,
    start: Int,
    end: Int,
    file: String,
    model: String,
    keepMs: Long,
    stood: () -> String?,
  ) {
    val from = maxOf(0, start - BEFORE)
    val to = minOf(text.length, end + AFTER)
    pending.add(
      PendingStyle(
        text.subSequence(start, end).toString(),
        text.subSequence(from, start).toString(),
        text.subSequence(end, to).toString(),
        file,
        model,
        ticker.nowMs() + keepMs,
        stood,
      )
    )
  }

  /** How many suggestions still wait to be judged. */
  @Synchronized
  fun waiting(): Int = pending.size

  /**
   * Judges and records every suggestion that is due. One whose document
   * is gone is dropped unjudged. Returns how many were recorded.
   */
  @Synchronized
  fun judgeDue(): Int {
    val now = ticker.nowMs()
    var recorded = 0
    val each = pending.iterator()
    while (each.hasNext()) {
      val next = each.next()
      if (now < next.dueMs) continue
      each.remove()
      val stood = next.stood() ?: continue
      val outcome = StyleJudge.outcome(next.offered, stood)
      val kept = if (outcome == StyleOutcome.KEPT) stood else ""
      memory.record(
        outcome,
        next.file,
        next.model,
        next.before,
        next.offered,
        kept,
        next.after,
      )
      recorded += 1
    }
    return recorded
  }

  companion object {
    /** Characters of code before and after a suggestion that are kept. */
    const val BEFORE: Int = 1500
    const val AFTER: Int = 500
  }
}
