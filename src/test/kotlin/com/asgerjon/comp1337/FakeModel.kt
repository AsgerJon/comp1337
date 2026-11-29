package com.asgerjon.comp1337

import kotlinx.coroutines.yield

/**
 * A scripted [CompletionModel] that records how it was called. With
 * [suspending], every call really suspends before answering, so the
 * caller's coroutine state machine resumes from a dispatch.
 */
class FakeModel(private val suspending: Boolean) : CompletionModel {
  /** One recorded completion call. */
  class Call(
    val prefix: String,
    val suffix: String,
    val config: CompletionConfig,
  )

  var answer: () -> String? = { "" }
  var warmupAnswer: () -> Boolean = { true }

  val calls: MutableList<Call> = mutableListOf()
  val warmups: MutableList<CompletionConfig> = mutableListOf()

  override suspend fun complete(
    prefix: String,
    suffix: String,
    config: CompletionConfig,
  ): String? {
    calls += Call(prefix, suffix, config)
    pause()
    return answer()
  }

  override suspend fun warmupOnce(config: CompletionConfig): Boolean {
    warmups += config
    pause()
    return warmupAnswer()
  }

  private suspend fun pause() {
    if (suspending) yield()
  }
}
