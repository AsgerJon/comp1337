package com.asgerjon.comp1337

import kotlinx.coroutines.yield

/**
 * A scripted [CompletionModel] that records how it was called. With
 * [suspending], every call really suspends before answering, so the
 * caller's coroutine state machine resumes from a dispatch.
 */
class FakeModel(private val suspending: Boolean) : CompletionModel {
  /** One recorded completion call. */
  class Call(val prompt: Prompt, val config: CompletionConfig)

  var answer: () -> String? = { "" }
  var truncated: Boolean = false
  var warmupAnswer: () -> Boolean = { true }

  val calls: MutableList<Call> = mutableListOf()
  val warmups: MutableList<CompletionConfig> = mutableListOf()
  val warmPrompts: MutableList<Prompt> = mutableListOf()

  override suspend fun complete(
    prompt: Prompt,
    config: CompletionConfig,
  ): Completion? {
    calls += Call(prompt, config)
    pause()
    return answer()?.let { Completion(it, truncated) }
  }

  override suspend fun warmupOnce(
    prompt: Prompt,
    config: CompletionConfig,
  ): Boolean {
    warmups += config
    warmPrompts += prompt
    pause()
    return warmupAnswer()
  }

  private suspend fun pause() {
    if (suspending) yield()
  }
}
