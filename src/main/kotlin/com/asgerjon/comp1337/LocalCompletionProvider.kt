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

/**
 * IDE glue for the inline completion extension point. The flow itself
 * lives in [CompletionEngine]; this class only adapts platform types.
 */
class LocalCompletionProvider : InlineCompletionProvider {
  override val id: InlineCompletionProviderID =
    InlineCompletionProviderID("comp1337")

  override val insertHandler = StyleInsertHandler()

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
    val text = engine.suggest(settings, direct) { config ->
      readAction {
        CaretWindow.around(
          request.document.charsSequence,
          request.endOffset,
          config,
          request.file.name,
        )
      }
    }
    if (text.isEmpty()) return InlineCompletionSuggestion.Empty
    return object : InlineCompletionSingleSuggestion {
      override suspend fun getVariant(): InlineCompletionVariant =
        InlineCompletionVariant.build {
          emit(InlineCompletionGrayTextElement(text))
        }
    }
  }
}
