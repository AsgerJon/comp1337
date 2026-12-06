package com.asgerjon.comp1337

/**
 * The whole completion flow minus the IDE: validate settings, debounce,
 * read the caret window, ask the model, prune and clean the answer,
 * route every user-fixable failure to [notify] via [health], and keep
 * [status] current for the status bar. Cancellation is never swallowed,
 * so stale requests die quietly; a cancelled request takes its status
 * off the board again. A request tells the board when it is over and
 * how, so that it never hides a newer request that is still asking.
 * While the settings say paused, nothing is asked and nothing is said:
 * the pause itself is shown by whoever paused, never by a request,
 * which may have started before the pause was over. A request that
 * fails because the model server was stopped on purpose, by a pause or
 * by removing a model, is not a problem either and ends quietly: it
 * met a [ServerStopped], or the count of [stops] moved while it ran.
 */
class CompletionEngine(
  private val model: CompletionModel,
  private val histories: HistorySource,
  private val health: HealthTracker,
  private val notify: (Notice) -> Unit,
  private val sleep: suspend (Long) -> Unit,
  private val status: StatusBoard,
  private val stops: StopCounter,
  private val ticker: Ticker,
) {
  /**
   * Returns the ghost text to show, or "" for none. [read] captures the
   * caret window once the debounce has passed; [scope] cuts the answer
   * at the end of the code construct around the caret, before it is
   * cleaned. An answer cut off by the token limit loses its unfinished
   * last line first.
   */
  suspend fun suggest(
    settings: Comp1337Settings.State,
    direct: Boolean,
    read: suspend (CompletionConfig) -> CaretWindow?,
    scope: suspend (String) -> String,
  ): String {
    val seen = stops.count()
    try {
      val config = CompletionConfig.from(settings)
      if (!config.enabled) return ""
      if (!direct) sleep(config.debounceMs.toLong())
      val window = read(config) ?: return ""
      val shown =
        status.showDuring(StatusKind.THINKING, "Asking ${config.modelName}")
      val started = ticker.nowMs()
      val text = try {
        ask(config, window, scope, shown)
      } catch (e: Comp1337Exception) {
        if (stopped(e, seen)) {
          shown.drop()
        } else {
          shown.end(noted(e), e.reason)
        }
        return ""
      } catch (e: Exception) {
        // Cancelled, as a rule: the request is over and reports nothing.
        shown.drop()
        throw e
      } ?: return ""
      val took = "in ${ticker.nowMs() - started} ms"
      val detail = if (text.isEmpty()) {
        "Last request: nothing to suggest here ($took)"
      } else {
        "Last suggestion: ${text.length} characters $took from " +
          config.modelName
      }
      shown.end(StatusKind.READY, detail)
      return text
    } catch (e: Comp1337Exception) {
      failed(e)
      return ""
    }
  }

  /**
   * Warms the model if enabled, reporting failures like a request. The
   * warmup prompt is the history library plus the window [read] returns,
   * where the user will start typing, so the GPU kernels and the prompt
   * cache (above all the library) are ready for it; with no window the
   * code part is a small stand-in. Returns true only if a warmup request
   * succeeded in this call.
   */
  suspend fun warmup(
    settings: Comp1337Settings.State,
    read: suspend (CompletionConfig) -> CaretWindow?,
  ): Boolean {
    val seen = stops.count()
    try {
      val config = CompletionConfig.from(settings)
      if (!config.enabled) return false
      val window = read(config)
      val prompt = if (window == null) {
        prompt(STAND_IN_PREFIX, STAND_IN_SUFFIX, config)
      } else {
        prompt(window.prefix, window.suffix, config)
      }
      if (!model.warmupOnce(prompt, config)) return false
      health.success()?.let(notify)
      status.show(StatusKind.READY, "${config.modelName} is warmed up")
      return true
    } catch (e: Comp1337Exception) {
      if (!stopped(e, seen)) failed(e)
      return false
    }
  }

  /**
   * The cleaned answer, or null if the model timed out, which is then
   * what [shown] ends with.
   */
  private suspend fun ask(
    config: CompletionConfig,
    window: CaretWindow,
    scope: suspend (String) -> String,
    shown: Showing,
  ): String? {
    val request = prompt(window.prefix, window.suffix, config)
    val raw = model.complete(request, config)
    if (raw == null) {
      health.timeout(config.timeoutMs)?.let(notify)
      shown.end(
        StatusKind.SLOW,
        "No answer within ${config.timeoutMs} ms",
      )
      return null
    }
    health.success()?.let(notify)
    val whole = if (raw.truncated) {
      raw.text.substringBeforeLast('\n', "")
    } else {
      raw.text
    }
    return CompletionCleaner.clean(scope(whole), window.suffix)
  }

  private fun prompt(
    prefix: String,
    suffix: String,
    config: CompletionConfig,
  ): Prompt {
    val history = if (config.useHistory) {
      histories.files(config)
    } else {
      listOf()
    }
    return Prompt(prefix, suffix, history)
  }

  /**
   * Whether [e] only says that the server was stopped on purpose: it
   * is a [ServerStopped], or a stop came since the count was [seen].
   */
  private fun stopped(e: Comp1337Exception, seen: Int): Boolean =
    e is ServerStopped || stops.count() != seen

  /** Reports the failure [e] that no request on the board ends with. */
  private fun failed(e: Comp1337Exception) {
    status.show(noted(e), e.reason)
  }

  /**
   * Counts the failure [e], with a notice when one is due, and returns
   * the kind of status it is to be shown as.
   */
  private fun noted(e: Comp1337Exception): StatusKind {
    health.failure(e.reason, e.fix)?.let(notify)
    return if (e.fix == Fix.INSTALL_MANAGED) {
      StatusKind.NEEDS_DOWNLOAD
    } else {
      StatusKind.ERROR
    }
  }

  companion object {
    /** What the status says while paused. */
    const val PAUSED: String = "Resume it in Settings | Tools | comp1337"
  }
}

/** The warmup prompt when no editor gives a better one. */
private const val STAND_IN_PREFIX = "def warmup("
private const val STAND_IN_SUFFIX = "):\n  pass\n"
