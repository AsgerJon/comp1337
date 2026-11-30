package com.asgerjon.comp1337

import java.util.concurrent.CopyOnWriteArrayList

/**
 * The single source of truth for the status bar widget: the engine,
 * the server supervisor and the download task report here, every open
 * status bar listens. Repeating the current status notifies no one.
 */
class StatusBoard {
  @Volatile
  private var current = Status(StatusKind.READY, "No request yet")

  private val listeners = CopyOnWriteArrayList<StatusListener>()

  /** The status right now. */
  fun current(): Status = current

  /** Changes the status and tells every listener, unless unchanged. */
  @Synchronized
  fun show(kind: StatusKind, detail: String) {
    val old = current
    if (kind == old.kind && detail == old.detail) return
    val next = Status(kind, detail)
    current = next
    for (listener in listeners) listener.changed(next)
  }

  /** Puts [status] back, as after a cancelled request. */
  fun restore(status: Status) {
    show(status.kind, status.detail)
  }

  /** Adds [listener] until the returned handle is closed. */
  fun listen(listener: StatusListener): AutoCloseable {
    listeners.add(listener)
    return AutoCloseable { listeners.remove(listener) }
  }
}
