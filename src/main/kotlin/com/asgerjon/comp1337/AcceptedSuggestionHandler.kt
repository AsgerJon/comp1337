package com.asgerjon.comp1337

// Wildcard only because these FQNs exceed the 77-column limit.
import com.intellij.codeInsight.inline.completion.*
import com.intellij.codeInsight.inline.completion.elements.*
import com.intellij.openapi.components.service

/**
 * IDE glue: does the platform's usual post-insert work, then hands the
 * inserted range to [LocalModelService.accepted], which decides whether
 * it joins the history.
 */
class AcceptedSuggestionHandler : InlineCompletionInsertHandler {
  override fun afterInsertion(
    environment: InlineCompletionInsertEnvironment,
    elements: List<InlineCompletionElement>,
  ) {
    DefaultInlineCompletionInsertHandler.INSTANCE
      .afterInsertion(environment, elements)
    service<LocalModelService>().accepted(
      environment.editor.document,
      environment.insertedRange,
      environment.file.name,
      environment.file.project,
      // Without a request there is nothing for earlier pieces to match.
      environment.request ?: Any(),
      false,
    )
  }
}
