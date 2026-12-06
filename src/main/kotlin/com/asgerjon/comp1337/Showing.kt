package com.asgerjon.comp1337

/**
 * A status that a [StatusBoard] shows for as long as something runs, a
 * request to the model for example: what [StatusBoard.showDuring] hands
 * out. Whoever holds it says when the run is over, either by taking the
 * status away with [drop] or by saying how the run ended with [end].
 */
class Showing internal constructor(
  private val board: StatusBoard,
  internal val status: Status,
) {
  /**
   * Takes the status away and reports nothing, as after a cancelled
   * request. Does nothing if the status is not on the board any more.
   */
  fun drop() {
    board.dropped(this)
  }

  /**
   * Takes the status away and reports [kind] and [detail] in its
   * place. If something newer is still running, the report is shown
   * once that is over.
   */
  fun end(kind: StatusKind, detail: String) {
    board.ended(this, kind, detail)
  }
}
