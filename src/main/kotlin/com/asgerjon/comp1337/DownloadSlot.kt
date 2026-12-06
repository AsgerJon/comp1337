package com.asgerjon.comp1337

/**
 * The one download that may run at a time, and how to cancel it. The
 * slot is taken when a download is asked for, on the thread that asks,
 * so two requests cannot both get it. The download says how it is
 * cancelled once it runs; a cancel that comes before that is kept and
 * carried out then. Thread-safe.
 */
class DownloadSlot {
  private var model: ManagedModel? = null
  private var cancel: Runnable? = null
  private var cancelled = false

  /** Takes the slot for [model], or returns false if it is taken. */
  @Synchronized
  fun take(model: ManagedModel): Boolean {
    if (this.model != null) return false
    this.model = model
    return true
  }

  /**
   * Says that the download that has the slot is cancelled by [how],
   * and runs it at once if a cancel came already.
   */
  @Synchronized
  fun cancelWith(how: Runnable) {
    cancel = how
    if (cancelled) how.run()
  }

  /** Cancels the download that has the slot, if one has. */
  @Synchronized
  fun cancel() {
    if (model == null) return
    cancelled = true
    cancel?.run()
  }

  /** Gives the slot back, with whatever was said about cancelling. */
  @Synchronized
  fun free() {
    model = null
    cancel = null
    cancelled = false
  }
}
