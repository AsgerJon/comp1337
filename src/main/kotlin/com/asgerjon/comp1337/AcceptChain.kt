package com.asgerjon.comp1337

import com.intellij.openapi.Disposable
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.RangeMarker

/**
 * IDE glue: the acceptance that the next piece of the same suggestion
 * would join. [session] is the request the suggestion answered,
 * [marker] follows the accepted text in [document], [entry] is what
 * the ledger holds for it, [current] reads the text as it is now, and
 * disposing [watch] ends the watch for an Undo.
 */
class AcceptChain(
  val session: Any,
  val document: Document,
  val marker: RangeMarker,
  val entry: PendingFeedback,
  val current: () -> String?,
  val watch: Disposable,
)
