package com.asgerjon.comp1337

import java.util.concurrent.CopyOnWriteArrayList

/**
 * The single source of truth for the status bar widget and the settings
 * page: the engine, the server supervisor and the download task report
 * here, and whoever shows the status listens. Repeating the current
 * status notifies no one. While paused, reports are ignored, so a
 * request that was still running cannot overwrite the pause.
 *
 * The board shows the newest report, or on top of it the status of the
 * newest request that is still running; see [showDuring]. It tells the
 * requests apart. When two of them overlap, what it shows is therefore
 * the same whichever of them is over first.
 */
class StatusBoard {
  @Volatile
  private var current = Status(StatusKind.STARTING, FIRST)

  /** The newest report: what is shown when nothing is running. */
  private var reported = current

  /** What is running and has not been reported over, oldest first. */
  private val running = ArrayList<Showing>()

  private var paused = false

  private val listeners = CopyOnWriteArrayList<StatusListener>()

  /** The status right now. */
  fun current(): Status = current

  /**
   * Reports [kind] and [detail] and tells every listener, unless the
   * status is unchanged or the board is paused. The report is news
   * about the model itself, a server that is starting for example: it
   * is shown at once, in place of whatever is running.
   */
  @Synchronized
  fun show(kind: StatusKind, detail: String) {
    if (paused) return
    running.clear()
    report(kind, detail)
  }

  /** Shows paused with [detail]; [show] is ignored until [resume]. */
  @Synchronized
  fun pause(detail: String) {
    paused = true
    running.clear()
    report(StatusKind.PAUSED, detail)
  }

  /** Ends a pause, showing [kind] and [detail] until the next report. */
  @Synchronized
  fun resume(kind: StatusKind, detail: String) {
    paused = false
    report(kind, detail)
  }

  /**
   * Shows [kind] and [detail] for as long as something runs, a request
   * for example, and returns what ends that. Of several that run, the
   * one that began last is shown. When one is dropped, or ends with a
   * report of its own, the board shows the newest that still runs, and
   * the newest report once none does: a request that is over never
   * hides one that is not, and never puts an old status back over a
   * newer report. While paused nothing is shown.
   */
  @Synchronized
  fun showDuring(kind: StatusKind, detail: String): Showing {
    val mine = Showing(this, Status(kind, detail))
    if (paused) return mine
    running.add(mine)
    refresh()
    return mine
  }

  /** [Showing.drop] of [showing]. */
  @Synchronized
  internal fun dropped(showing: Showing) {
    running.remove(showing)
    refresh()
  }

  /** [Showing.end] of [showing] with [kind] and [detail]. */
  @Synchronized
  internal fun ended(showing: Showing, kind: StatusKind, detail: String) {
    if (paused) return
    running.remove(showing)
    report(kind, detail)
  }

  /** Adds [listener] until the returned handle is closed. */
  fun listen(listener: StatusListener): AutoCloseable {
    listeners.add(listener)
    return AutoCloseable { listeners.remove(listener) }
  }

  private fun report(kind: StatusKind, detail: String) {
    reported = Status(kind, detail)
    refresh()
  }

  /** Shows what is to be shown now, and tells the listeners if new. */
  private fun refresh() {
    val newest = running.lastOrNull()
    val next = if (newest == null) reported else newest.status
    val old = current
    if (next.kind == old.kind && next.detail == old.detail) return
    current = next
    for (listener in listeners) listener.changed(next)
  }

  private companion object {
    const val FIRST = "Waiting for the first request"
  }
}
