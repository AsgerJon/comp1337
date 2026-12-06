package com.asgerjon.comp1337

import com.intellij.codeInsight.inline.completion.InlineCompletionEvent
import com.intellij.codeInsight.inline.completion.InlineCompletionProvider
import com.intellij.codeInsight.inline.completion.InlineCompletionProviderID
import com.intellij.codeInsight.inline.completion.InlineCompletionRequest
// Wildcards only because these FQNs exceed the 77-column limit.
import com.intellij.codeInsight.inline.completion.elements.*
import com.intellij.codeInsight.inline.completion.suggestion.*
import com.intellij.openapi.application.readAction
import com.intellij.openapi.components.service
import com.intellij.openapi.util.UserDataHolderBase
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.PsiNameIdentifierOwner

/**
 * IDE glue for the inline completion extension point. The flow itself
 * lives in [CompletionEngine]; this class only adapts platform types.
 */
class LocalCompletionProvider : InlineCompletionProvider {
  override val id: InlineCompletionProviderID =
    InlineCompletionProviderID("comp1337")

  override val insertHandler = AcceptedSuggestionHandler()

  override val suggestionUpdateManager = PieceUpdates()

  override fun isEnabled(event: InlineCompletionEvent): Boolean =
    service<Comp1337Settings>().state.enabled &&
      TriggerPolicy.accepts(event)

  override suspend fun getSuggestion(
    request: InlineCompletionRequest,
  ): InlineCompletionSuggestion {
    val engine = service<LocalModelService>().engine
    val settings = service<Comp1337Settings>().state
    val direct = TriggerPolicy.isDirect(request.event)
    // endOffset is the caret; startOffset is before the typed character.
    val read: suspend (CompletionConfig) -> CaretWindow? = { config ->
      readAction {
        CaretWindow.around(
          request.document.charsSequence,
          request.endOffset,
          config,
        )
      }
    }
    val text = engine.suggest(settings, direct, read) { completion ->
      if (completion.isEmpty()) completion else readAction {
        scoped(request, completion)
      }
    }
    if (text.isEmpty()) return InlineCompletionSuggestion.Empty
    return object : InlineCompletionSingleSuggestion {
      override suspend fun getVariant(): InlineCompletionVariant {
        // The request travels with the suggestion, for PieceUpdates.
        val data = UserDataHolderBase()
        data.putUserData(PieceUpdates.REQUEST, request)
        return InlineCompletionVariant.build(data) {
          emit(InlineCompletionGrayTextElement(text))
        }
      }
    }
  }

  /**
   * Parses the file as it would read with [completion] at the caret and
   * lets [ScopeCut] trim it to the named element around the caret.
   */
  private fun scoped(
    request: InlineCompletionRequest,
    completion: String,
  ): String {
    val caret = request.endOffset
    val chars = request.document.charsSequence
    val text = chars.subSequence(0, caret).toString() + completion +
      chars.subSequence(caret, chars.length)
    val copy = PsiFileFactory.getInstance(request.file.project)
      .createFileFromText(request.file.name, request.file.language, text)
    val spans = mutableListOf<Pair<Int, Int>>()
    var element = copy.findElementAt(caret)
    while (element != null) {
      if (element is PsiNameIdentifierOwner) {
        val range = element.textRange
        spans.add(range.startOffset to range.endOffset)
      }
      element = element.parent
    }
    return ScopeCut.cut(completion, text, caret, spans)
  }
}
