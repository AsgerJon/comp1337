package com.asgerjon.comp1337

import com.intellij.codeInsight.inline.completion.InlineCompletionEvent
import com.intellij.codeInsight.inline.completion.InlineCompletionProvider
import com.intellij.codeInsight.inline.completion.InlineCompletionProviderID
import com.intellij.codeInsight.inline.completion.InlineCompletionRequest
import com.intellij.codeInsight.inline.completion.elements.InlineCompletionGrayTextElement
import com.intellij.codeInsight.inline.completion.suggestion.InlineCompletionSingleSuggestion
import com.intellij.codeInsight.inline.completion.suggestion.InlineCompletionSuggestion
import com.intellij.codeInsight.inline.completion.suggestion.InlineCompletionVariant
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.components.service
import com.intellij.openapi.diagnostic.Logger

class LocalCompletionProvider : InlineCompletionProvider {
    override val id: InlineCompletionProviderID = InlineCompletionProviderID("comp1337")

    override fun isEnabled(event: InlineCompletionEvent): Boolean {
        val enabled = service<Comp1337Settings>().state.enabled
        LOG.info("comp1337: isEnabled(event=${event::class.simpleName}) -> $enabled")
        return enabled
    }

    override suspend fun getSuggestion(request: InlineCompletionRequest): InlineCompletionSuggestion {
        val settings = service<Comp1337Settings>().state
        if (!settings.enabled) return InlineCompletionSuggestion.Empty

        val offset = request.startOffset
        val text = ReadAction.compute<String, RuntimeException> { request.document.text }
        if (offset < 0 || offset > text.length) return InlineCompletionSuggestion.Empty

        val prefix = text.substring(0, offset).takeLast(settings.prefixChars)
        val suffix = text.substring(offset).take(settings.suffixChars)

        val startedAt = System.currentTimeMillis()
        val completion = service<LocalModelService>().complete(prefix, suffix, settings)
        val elapsed = System.currentTimeMillis() - startedAt

        if (completion.isNullOrBlank()) {
            LOG.info("comp1337: no completion at offset=$offset after ${elapsed}ms")
            return InlineCompletionSuggestion.Empty
        }
        LOG.info("comp1337: ${completion.length} chars at offset=$offset in ${elapsed}ms")

        return object : InlineCompletionSingleSuggestion {
            override suspend fun getVariant(): InlineCompletionVariant =
                InlineCompletionVariant.build {
                    emit(InlineCompletionGrayTextElement(completion))
                }
        }
    }

    companion object {
        private val LOG = Logger.getInstance(LocalCompletionProvider::class.java)
    }
}
