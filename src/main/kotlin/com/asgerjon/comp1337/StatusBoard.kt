package com.asgerjon.comp1337

import java.util.concurrent.CopyOnWriteArrayList

/**
 * The single source of truth for the status bar widget and the settings
 * page: the engine, the server supervisor and the download task report
 * here, and whoever shows the status listens. Repeating the current
 * status notifies no one. While paused, reports are ignored, so a
 * request that was still running cannot overwrite the pause.
 */
class StatusBoard {
  @Volatile
  private var current = Status(StatusKind.STARTING, FIRST)

  private var paused = false

  private val listeners = CopyOnWriteArrayList<StatusListener>()

  /** The status right now. */
  fun current(): Status = current

  /**
   * Changes the status and tells every listener, unless it is unchanged
   * or the board is paused.
   */
  @Synchronized
  fun show(kind: StatusKind, detail: String) {
    if (paused) return
    change(kind, detail)
  }

  /** Shows paused with [detail]; [show] is ignored until [resume]. */
  @Synchronized
  fun pause(detail: String) {
    paused = true
    change(StatusKind.PAUSED, detail)
  }

  /** Ends a pause, showing [kind] and [detail] until the next report. */
  @Synchronized
  fun resume(kind: StatusKind, detail: String) {
    paused = false
    change(kind, detail)
  }

  /**
   * Shows [kind] and [detail] like [show], and returns what puts the
   * status back that it replaced, as after a cancelled request. Putting
   * back does nothing if the status has changed since: then somebody
   * else has reported, and that report is newer than the old status.
   */
  @Synchronized
  fun showDuring(kind: StatusKind, detail: String): Runnable {
    val before = current
    show(kind, detail)
    val mine = current
    return Runnable { putBack(mine, before) }
  }

  @Synchronized
  private fun putBack(mine: Status, before: Status) {
    if (current === mine) show(before.kind, before.detail)
  }

  /** Adds [listener] until the returned handle is closed. */
  fun listen(listener: StatusListener): AutoCloseable {
    listeners.add(listener)
    return AutoCloseable { listeners.remove(listener) }
  }

  private fun change(kind: StatusKind, detail: String) {
    val old = current
    if (kind == old.kind && detail == old.detail) return
    val next = Status(kind, detail)
    current = next
    for (listener in listeners) listener.changed(next)
  }

  private companion object {
    const val FIRST = "Waiting for the first request"
  }
}
