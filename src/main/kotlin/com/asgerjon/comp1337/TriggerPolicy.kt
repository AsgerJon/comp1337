package com.asgerjon.comp1337

import com.intellij.codeInsight.inline.completion.InlineCompletionEvent

/** Decides which editor events are worth a model request. */
object TriggerPolicy {
  /**
   * Typing and the explicit "show inline completion" action trigger;
   * caret moves, focus changes, lookup churn and the rest do not.
   */
  fun accepts(event: InlineCompletionEvent): Boolean =
    event is InlineCompletionEvent.DocumentChange || isDirect(event)

  /** An explicit request skips the typing debounce. */
  fun isDirect(event: InlineCompletionEvent): Boolean =
    event is InlineCompletionEvent.DirectCall
}
