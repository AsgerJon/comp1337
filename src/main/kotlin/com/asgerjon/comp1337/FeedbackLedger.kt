package com.asgerjon.comp1337

/**
 * Turns accepted suggestions into history entries. Only suggestions are
 * ever recorded, never what the user types. The caller decides how much
 * of an acceptance is an entry, one line at most by [EntryCut], and
 * joins the pieces of a line taken a word at a time with [withdraw].
 * - undone with Undo: recorded at once as [FeedbackLabel.UNDONE];
 * - exactly as inserted when the keep time ends: [FeedbackLabel.ACCEPTED];
 * - edited or deleted by hand in the meantime: dropped, since part of it
 *   probably helped and part did not.
 * Thread-safe.
 */
class FeedbackLedger(
  private val log: FeedbackLog,
  private val ticker: Ticker,
) {
  private val pending = mutableListOf<PendingFeedback>()

  /**
   * Notes that `text[start, end)` was just inserted from a suggestion,
   * to be checked [keepMs] from now by reading [current].
   */
  @Synchronized
  fun accepted(
    text: CharSequence,
    start: Int,
    end: Int,
    file: String,
    model: String,
    keepMs: Long,
    current: () -> String?,
  ): PendingFeedback {
    val from = maxOf(0, start - BEFORE)
    val to = minOf(text.length, end + AFTER)
    val entry = PendingFeedback(
      text.subSequence(start, end).toString(),
      text.subSequence(from, start).toString(),
      text.subSequence(end, to).toString(),
      file,
      model,
      ticker.nowMs() + keepMs,
      current,
    )
    pending.add(entry)
    return entry
  }

  /**
   * Records [entry] as undone if it is still waiting. Returns false if
   * it was already judged or dropped.
   */
  @Synchronized
  fun undone(entry: PendingFeedback): Boolean {
    if (!pending.remove(entry)) return false
    write(FeedbackLabel.UNDONE, entry)
    return true
  }

  /**
   * Forgets [entry] without recording anything, as when a longer
   * acceptance that includes it takes its place. Returns false if it
   * was already judged or dropped.
   */
  @Synchronized
  fun withdraw(entry: PendingFeedback): Boolean = pending.remove(entry)

  /** How many suggestions still wait to be checked. */
  @Synchronized
  fun waiting(): Int = pending.size

  /**
   * Checks every suggestion that is due: still exactly as inserted is
   * recorded as accepted, anything else is dropped. Returns how many
   * were recorded.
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
      if (next.current() != next.suggestion) continue
      write(FeedbackLabel.ACCEPTED, next)
      recorded += 1
    }
    return recorded
  }

  private fun write(label: FeedbackLabel, entry: PendingFeedback) {
    log.record(
      label,
      entry.file,
      entry.model,
      entry.before,
      entry.suggestion,
      entry.after,
    )
  }

  companion object {
    /** Characters of code before and after a suggestion that are kept. */
    const val BEFORE: Int = 1500
    const val AFTER: Int = 500
  }
}
