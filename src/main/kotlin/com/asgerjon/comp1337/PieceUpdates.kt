package com.asgerjon.comp1337

// Wildcards only because these FQNs exceed the 77-column limit.
import com.intellij.codeInsight.inline.completion.*
import com.intellij.codeInsight.inline.completion.suggestion.*
import com.intellij.openapi.components.service
import com.intellij.openapi.util.Key
import com.intellij.openapi.util.TextRange

/**
 * IDE glue: lets the platform take the next word or line of a
 * suggestion as it always does, and tells [LocalModelService] what
 * that put into the document, so a piece counts as accepted like a
 * whole suggestion does. It finds the request, and through it the
 * editor, in the data that [LocalCompletionProvider] gave the
 * suggestion under [REQUEST].
 */
class PieceUpdates : InlineCompletionSuggestionUpdateManager.Default() {
  override fun onInsertNextWord(
    event: InlineCompletionEvent.InsertNextWord,
    variant: InlineCompletionVariant.Snapshot,
  ): InlineCompletionSuggestionUpdateManager.UpdateResult =
    recorded(variant, true) { super.onInsertNextWord(event, variant) }

  override fun onInsertNextLine(
    event: InlineCompletionEvent.InsertNextLine,
    variant: InlineCompletionVariant.Snapshot,
  ): InlineCompletionSuggestionUpdateManager.UpdateResult =
    recorded(variant, false) { super.onInsertNextLine(event, variant) }

  /**
   * Runs [insert] and reports what it put in front of the caret, which
   * is a word if [word] says so and else a line.
   */
  private fun recorded(
    variant: InlineCompletionVariant.Snapshot,
    word: Boolean,
    insert: () -> InlineCompletionSuggestionUpdateManager.UpdateResult,
  ): InlineCompletionSuggestionUpdateManager.UpdateResult {
    val request = variant.data.getUserData(REQUEST) ?: return insert()
    val caret = request.editor.caretModel
    val from = caret.offset
    val result = insert()
    val to = caret.offset
    if (to > from) {
      service<LocalModelService>().accepted(
        request.document,
        TextRange(from, to),
        request.file.name,
        request.file.project,
        request,
        word,
      )
    }
    return result
  }

  companion object {
    /** The request a suggestion answers, kept with the suggestion. */
    val REQUEST: Key<InlineCompletionRequest> =
      Key.create("comp1337.request")
  }
}
