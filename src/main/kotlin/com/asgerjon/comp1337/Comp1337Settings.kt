package com.asgerjon.comp1337

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

/**
 * Raw persisted settings. Nothing reads these fields directly at request
 * time; [CompletionConfig.from] validates them into an immutable snapshot.
 *
 * A [State] that has been published is not written to again. Whoever
 * changes the settings does it through [update], which publishes a
 * changed copy in one step: a request on another thread reads the
 * settings from before the change or from after it, never half of each.
 */
@Service(Service.Level.APP)
@State(name = "Comp1337Settings", storages = [Storage("comp1337.xml")])
class Comp1337Settings : PersistentStateComponent<Comp1337Settings.State> {
  class State {
    var enabled: Boolean = true
    var mode: String = ServerMode.MANAGED.id
    var managedModel: String = ManagedModel.QWEN_1_5B.id
    var useGpu: Boolean = true
    var recordFeedback: Boolean = true
    var recordWords: Boolean = false
    var useHistory: Boolean = true
    var historyChars: Int = 60_000
    var keepSeconds: Int = 30
    var backend: String = Backend.OPENAI.id
    var endpoint: String = "http://127.0.0.1:1234/v1"
    var model: String = "qwen2.5-coder-1.5b"
    var fimTemplate: String = FimTemplate.QWEN.id
    var maxTokens: Int = 64
    var prefixChars: Int = 4000
    var suffixChars: Int = 1000
    var timeoutMs: Int = 1500
    var debounceMs: Int = 100

    /** A copy to change before it is published. */
    fun copy(): State {
      val copy = State()
      copy.enabled = enabled
      copy.takePage(this)
      return copy
    }

    /**
     * Takes from [from] what the settings page edits: everything but
     * [enabled], which Pause and Resume change at once and on their
     * own.
     */
    fun takePage(from: State) {
      mode = from.mode
      managedModel = from.managedModel
      useGpu = from.useGpu
      recordFeedback = from.recordFeedback
      recordWords = from.recordWords
      useHistory = from.useHistory
      historyChars = from.historyChars
      keepSeconds = from.keepSeconds
      backend = from.backend
      endpoint = from.endpoint
      model = from.model
      fimTemplate = from.fimTemplate
      maxTokens = from.maxTokens
      prefixChars = from.prefixChars
      suffixChars = from.suffixChars
      timeoutMs = from.timeoutMs
      debounceMs = from.debounceMs
    }
  }

  @Volatile
  private var state = State()

  override fun getState(): State = state

  override fun loadState(state: State) {
    this.state = state
  }

  /** Publishes the settings with [change] made to them, in one step. */
  @Synchronized
  fun update(change: (State) -> Unit) {
    val next = state.copy()
    change(next)
    state = next
  }
}
