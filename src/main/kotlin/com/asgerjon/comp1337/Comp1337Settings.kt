package com.asgerjon.comp1337

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

/**
 * Raw persisted settings. Nothing reads these fields directly at request
 * time; [CompletionConfig.from] validates them into an immutable snapshot.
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
  }

  @Volatile
  private var state = State()

  override fun getState(): State = state

  override fun loadState(state: State) {
    this.state = state
  }
}
