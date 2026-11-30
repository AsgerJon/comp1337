package com.asgerjon.comp1337

/**
 * The whole completion flow minus the IDE: validate settings, debounce,
 * read the caret window, ask the model, clean the answer, and route
 * every user-fixable failure to [notify] via [health]. Cancellation is
 * never caught here, so stale requests die quietly.
 */
class CompletionEngine(
  private val model: CompletionModel,
  private val style: StyleSource,
  private val health: HealthTracker,
  private val notify: (Notice) -> Unit,
  private val sleep: suspend (Long) -> Unit,
) {
  /**
   * Returns the ghost text to show, or "" for none. [read] captures the
   * caret window once the debounce has passed.
   */
  suspend fun suggest(
    settings: Comp1337Settings.State,
    direct: Boolean,
    read: suspend (CompletionConfig) -> CaretWindow?,
  ): String {
    try {
      val config = CompletionConfig.from(settings)
      if (!config.enabled) return ""
      if (!direct) sleep(config.debounceMs.toLong())
      val window = read(config) ?: return ""
      val examples = if (config.learnStyle) {
        style.examples(window.prefix, config.styleExamples)
      } else {
        listOf()
      }
      val prompt =
        Prompt(window.prefix, window.suffix, window.fileName, examples)
      val raw = model.complete(prompt, config)
      if (raw == null) {
        health.timeout(config.timeoutMs)?.let(notify)
        return ""
      }
      health.success()?.let(notify)
      return CompletionCleaner.clean(raw, window.suffix)
    } catch (e: Comp1337Exception) {
      health.failure(e.reason, e.fix)?.let(notify)
      return ""
    }
  }

  /**
   * Warms the model if enabled, reporting failures like a request.
   * Returns true only if a warmup request succeeded in this call.
   */
  suspend fun warmup(settings: Comp1337Settings.State): Boolean {
    try {
      val config = CompletionConfig.from(settings)
      if (!config.enabled) return false
      if (!model.warmupOnce(config)) return false
      health.success()?.let(notify)
      return true
    } catch (e: Comp1337Exception) {
      health.failure(e.reason, e.fix)?.let(notify)
      return false
    }
  }
}
