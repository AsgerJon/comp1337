package com.asgerjon.comp1337

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Engine behaviour, run twice: once with collaborators that answer
 * immediately and once with collaborators that suspend first, so every
 * suspension point is exercised on both of its paths.
 */
abstract class CompletionEngineContract {
  abstract val suspending: Boolean

  private val model = FakeModel(suspending)
  private val notices = mutableListOf<Notice>()
  private val sleeps = mutableListOf<Long>()
  private val reads = mutableListOf<CompletionConfig>()
  private var sleepFailure: Throwable? = null
  private var readFailure: Throwable? = null
  private var window: CaretWindow? = CaretWindow("pre", ")\nnext")
  private val scoped = mutableListOf<String>()
  private var scope: (String) -> String = { it }

  private suspend fun pause() {
    if (suspending) yield()
  }

  private val board = StatusBoard()
  private var now = 1_000L

  /** How often the model server was stopped on purpose so far. */
  private var stops = 0
  private var warmWindow: CaretWindow? = null
  private var warmFailure: Throwable? = null
  private val shown = mutableListOf<String>()

  init {
    board.listen { shown += "${it.kind.label}: ${it.detail}" }
  }

  private var library = listOf(HistoryFile("kept_1.py", "x = 1"))
  private val historyAsks = mutableListOf<CompletionConfig>()

  private val engine = CompletionEngine(
    model,
    { config ->
      historyAsks += config
      library
    },
    HealthTracker(2),
    { notices += it },
    {
      sleeps += it
      pause()
      sleepFailure?.let { failure -> throw failure }
    },
    board,
    { stops },
    { now },
  )

  private fun suggest(
    direct: Boolean = false,
    block: Comp1337Settings.State.() -> Unit = {},
  ): String = runBlocking {
    engine.suggest(
      settings(block),
      direct,
      {
        reads += it
        pause()
        readFailure?.let { failure -> throw failure }
        window
      },
      {
        scoped += it
        pause()
        scope(it)
      },
    )
  }

  private fun warmup(
    block: Comp1337Settings.State.() -> Unit = {},
  ): Boolean = runBlocking {
    engine.warmup(settings(block)) {
      pause()
      warmFailure?.let { failure -> throw failure }
      warmWindow
    }
  }

  private fun messages(): List<String> = notices.map { it.message }

  @Test
  fun disabledDoesNothingAndSaysNothing() {
    assertEquals("", suggest { enabled = false })
    assertFalse(warmup { enabled = false })
    assertTrue(shown.isEmpty())
    assertTrue(sleeps.isEmpty())
    assertTrue(reads.isEmpty())
    assertTrue(model.calls.isEmpty())
    assertTrue(model.warmups.isEmpty())
    assertTrue(notices.isEmpty())
  }

  @Test
  fun typingIsDebouncedBeforeReading() {
    model.answer = { "x" }
    assertEquals("x", suggest { debounceMs = 250 })
    assertEquals(listOf(250L), sleeps)
    assertEquals(250, reads.single().debounceMs)
  }

  @Test
  fun explicitCallsAreNotDebounced() {
    model.answer = { "x" }
    assertEquals("x", suggest(direct = true))
    assertTrue(sleeps.isEmpty())
    assertEquals(1, reads.size)
  }

  @Test
  fun noWindowMeansNoRequest() {
    window = null
    assertEquals("", suggest())
    assertTrue(shown.isEmpty())
    assertEquals(1, reads.size)
    assertTrue(model.calls.isEmpty())
    assertTrue(notices.isEmpty())
  }

  @Test
  fun answerIsCleanedAgainstTheSuffix() {
    model.answer = {
      now += 120
      "foo)  "
    }
    assertEquals("foo", suggest { maxTokens = 5 })
    val call = model.calls.single()
    assertEquals("pre", call.prompt.prefix)
    assertEquals(listOf("kept_1.py"), call.prompt.history.map { it.name })
    assertEquals(5, historyAsks.single().maxTokens)
    assertEquals(")\nnext", call.prompt.suffix)
    assertEquals(listOf("foo)  "), scoped)
    assertEquals(
      listOf(
        "thinking: Asking qwen2.5-coder-1.5b",
        "ready: Last suggestion: 3 characters in 120 ms from " +
          "qwen2.5-coder-1.5b",
      ),
      shown,
    )
    assertSame(reads.single(), call.config)
    assertEquals(5, call.config.maxTokens)
    assertTrue(notices.isEmpty())
  }

  @Test
  fun historyCanBeLeftOut() {
    model.answer = { "x" }
    suggest { useHistory = false }
    assertTrue(model.calls.single().prompt.history.isEmpty())
    assertTrue(historyAsks.isEmpty())
  }

  @Test
  fun aBrokenHistoryIsAnnounced() {
    library = listOf()
    model.answer = { "x" }
    val broken = Comp1337Exception("bad history", null, Fix.DELETE_FEEDBACK)
    val engineWithBrokenHistory = CompletionEngine(
      model,
      { throw broken },
      HealthTracker(2),
      { notices += it },
      {},
      board,
      { stops },
    ) { now }
    val text = runBlocking {
      engineWithBrokenHistory.suggest(settings {}, true, { window }) { it }
    }
    assertEquals("", text)
    assertSame(Fix.DELETE_FEEDBACK, notices.single().fix)
    assertTrue(model.calls.isEmpty())
  }

  @Test
  fun theScopeCutsBeforeTheAnswerIsCleaned() {
    model.answer = { "foo()\nbar()" }
    window = CaretWindow("pre", "")
    scope = { it.substringBefore('\n') + "   " }
    assertEquals("foo()", suggest())
    assertEquals(listOf("foo()\nbar()"), scoped)
  }

  @Test
  fun scopeFailuresAreAnnounced() {
    model.answer = { "x" }
    scope = { throw Comp1337Exception("cannot parse") }
    assertEquals("", suggest())
    assertEquals(listOf("cannot parse"), messages())
  }

  @Test
  fun cancellationDuringScopingIsNeverSwallowed() {
    model.answer = { "x" }
    scope = { throw CancellationException("typed again") }
    assertFailsWith<CancellationException> { suggest() }
    assertTrue(notices.isEmpty())
  }

  @Test
  fun aTruncatedAnswerLosesItsUnfinishedLine() {
    model.answer = { "a = 1\nb = 2\nret" }
    model.truncated = true
    window = CaretWindow("pre", "")
    assertEquals("a = 1\nb = 2", suggest())
    model.answer = { "single" }
    assertEquals("", suggest())
    assertEquals(listOf("a = 1\nb = 2", ""), scoped)
    assertTrue(notices.isEmpty())
  }

  @Test
  fun aFinishedAnswerKeepsItsLastLine() {
    model.answer = { "a = 1\nb = 2" }
    window = CaretWindow("pre", "")
    assertEquals("a = 1\nb = 2", suggest())
  }

  @Test
  fun timeoutsGiveNothingAndAreAnnouncedAtTheThreshold() {
    model.answer = { null }
    assertEquals("", suggest { timeoutMs = 700 })
    assertTrue(notices.isEmpty())
    assertEquals("", suggest { timeoutMs = 700 })
    assertEquals(1, notices.size)
    assertTrue(messages().single().contains("within 700 ms"))
    assertEquals("slow: No answer within 700 ms", shown.last())
  }

  @Test
  fun modelFailuresAreAnnounced() {
    model.answer = { throw Comp1337Exception("boom") }
    assertEquals("", suggest())
    assertEquals(listOf("boom"), messages())
    assertTrue(notices.single().isProblem)
    assertEquals("error: boom", shown.last())
  }

  @Test
  fun failureFixesReachTheNotice() {
    model.answer = {
      throw Comp1337Exception("missing", null, Fix.INSTALL_MANAGED)
    }
    assertEquals("", suggest())
    assertSame(Fix.INSTALL_MANAGED, notices.single().fix)
    assertEquals("needs download: missing", shown.last())
  }

  @Test
  fun warmupFailureFixesReachTheNotice() {
    model.warmupAnswer = {
      throw Comp1337Exception("missing", null, Fix.INSTALL_MANAGED)
    }
    assertFalse(warmup())
    assertSame(Fix.INSTALL_MANAGED, notices.single().fix)
    assertEquals(listOf("needs download: missing"), shown)
  }

  @Test
  fun repeatedFailuresAreAnnouncedOnce() {
    model.answer = { throw Comp1337Exception("boom") }
    assertEquals("", suggest())
    assertEquals("", suggest())
    assertEquals(listOf("boom"), messages())
    assertEquals(2, model.calls.size)
  }

  @Test
  fun invalidSettingsAreAnnouncedBeforeAnyWork() {
    assertEquals("", suggest { backend = "nope" })
    assertEquals(
      listOf("Unknown backend 'nope'; expected one of [openai, llamacpp]"),
      messages(),
    )
    assertTrue(sleeps.isEmpty())
    assertTrue(reads.isEmpty())
  }

  @Test
  fun recoveryIsAnnounced() {
    model.answer = { throw Comp1337Exception("boom") }
    suggest()
    model.answer = { "x" }
    assertEquals("x", suggest())
    assertEquals(
      listOf("boom", "Model server is answering again (was: boom)"),
      messages(),
    )
    assertFalse(notices[1].isProblem)
  }

  @Test
  fun cancellationDuringDebounceStopsEverything() {
    sleepFailure = CancellationException("typed again")
    assertFailsWith<CancellationException> { suggest() }
    assertTrue(shown.isEmpty())
    assertTrue(reads.isEmpty())
    assertTrue(model.calls.isEmpty())
    assertTrue(notices.isEmpty())
  }

  @Test
  fun cancellationDuringReadStopsTheRequest() {
    readFailure = CancellationException("typed again")
    assertFailsWith<CancellationException> { suggest() }
    assertTrue(model.calls.isEmpty())
    assertTrue(notices.isEmpty())
  }

  @Test
  fun aServerStoppedOnPurposeIsNotAProblem() {
    model.answer = { throw ServerStopped("llama-server was stopped") }
    assertEquals("", suggest())
    assertTrue(notices.isEmpty())
    assertEquals(
      listOf(
        "thinking: Asking qwen2.5-coder-1.5b",
        "starting: Waiting for the first request",
      ),
      shown,
    )
  }

  @Test
  fun aRequestThatFailsUnderAStopIsNotAProblem() {
    model.answer = {
      stops += 1
      throw Comp1337Exception("Cannot reach http://127.0.0.1:5000")
    }
    assertEquals("", suggest())
    assertTrue(notices.isEmpty())
    assertEquals(
      listOf(
        "thinking: Asking qwen2.5-coder-1.5b",
        "starting: Waiting for the first request",
      ),
      shown,
    )
  }

  @Test
  fun aWarmupStoppedOnPurposeIsNotAProblem() {
    model.warmupAnswer = { throw ServerStopped("comp1337 is paused") }
    assertFalse(warmup())
    assertTrue(notices.isEmpty())
    assertTrue(shown.isEmpty())
  }

  @Test
  fun aWarmupThatFailsUnderAStopIsNotAProblem() {
    model.warmupAnswer = {
      stops += 1
      throw Comp1337Exception("Cannot reach http://127.0.0.1:5000")
    }
    assertFalse(warmup())
    assertTrue(notices.isEmpty())
    assertTrue(shown.isEmpty())
  }

  @Test
  fun cancellationDuringTheModelCallIsNeverSwallowed() {
    model.answer = { throw CancellationException("stale") }
    assertFailsWith<CancellationException> { suggest() }
    assertTrue(notices.isEmpty())
    assertEquals(
      listOf(
        "thinking: Asking qwen2.5-coder-1.5b",
        "starting: Waiting for the first request",
      ),
      shown,
    )
  }

  /**
   * Makes the model's next answer [answer], given while a newer
   * request has put itself on the board. Returns what ends the newer.
   */
  private fun aNewerRequestAsksBefore(
    answer: () -> String?,
  ): () -> Unit {
    var newer: Showing? = null
    model.answer = {
      newer = board.showDuring(StatusKind.THINKING, "Asking again")
      answer()
    }
    return { checkNotNull(newer).drop() }
  }

  @Test
  fun anAnswerDoesNotHideANewerRequestThatIsStillAsking() {
    val newerIsOver = aNewerRequestAsksBefore { "x" }
    assertEquals("x", suggest())
    assertEquals("thinking: Asking again", shown.last())
    newerIsOver()
    assertEquals(
      "ready: Last suggestion: 1 characters in 0 ms from " +
        "qwen2.5-coder-1.5b",
      shown.last(),
    )
  }

  @Test
  fun aTimeoutDoesNotHideANewerRequestThatIsStillAsking() {
    val newerIsOver = aNewerRequestAsksBefore { null }
    assertEquals("", suggest { timeoutMs = 700 })
    assertEquals("thinking: Asking again", shown.last())
    newerIsOver()
    assertEquals("slow: No answer within 700 ms", shown.last())
  }

  @Test
  fun aFailureDoesNotHideANewerRequestThatIsStillAsking() {
    val newerIsOver = aNewerRequestAsksBefore {
      throw Comp1337Exception("boom")
    }
    assertEquals("", suggest())
    assertEquals(listOf("boom"), messages())
    assertEquals("thinking: Asking again", shown.last())
    newerIsOver()
    assertEquals("error: boom", shown.last())
  }

  @Test
  fun aCancelledRequestDoesNotHideANewerOneThatIsStillAsking() {
    val newerIsOver = aNewerRequestAsksBefore {
      throw CancellationException("stale")
    }
    assertFailsWith<CancellationException> { suggest() }
    assertEquals("thinking: Asking again", shown.last())
    newerIsOver()
    assertEquals("starting: Waiting for the first request", shown.last())
  }

  @Test
  fun aStoppedRequestDoesNotHideANewerOneThatIsStillAsking() {
    val newerIsOver = aNewerRequestAsksBefore {
      throw ServerStopped("llama-server was stopped")
    }
    assertEquals("", suggest())
    assertTrue(notices.isEmpty())
    assertEquals("thinking: Asking again", shown.last())
    newerIsOver()
    assertEquals("starting: Waiting for the first request", shown.last())
  }

  @Test
  fun anUnexpectedFailureTakesTheRequestOffTheBoard() {
    model.answer = { throw IllegalStateException("bug") }
    assertFailsWith<IllegalStateException> { suggest() }
    assertEquals(
      listOf(
        "thinking: Asking qwen2.5-coder-1.5b",
        "starting: Waiting for the first request",
      ),
      shown,
    )
  }

  @Test
  fun anEmptyAnswerSaysSo() {
    model.answer = { "   " }
    assertEquals("", suggest())
    assertEquals(
      "ready: Last request: nothing to suggest here (in 0 ms)",
      shown.last(),
    )
  }

  @Test
  fun warmupUsesTheEditorWindowOrAStandIn() {
    warmWindow = CaretWindow("class A:\n    ", "\n")
    assertTrue(warmup())
    val used = model.warmPrompts.single()
    assertEquals("class A:\n    ", used.prefix)
    assertEquals("\n", used.suffix)
    assertEquals(listOf("kept_1.py"), used.history.map { it.name })
  }

  @Test
  fun cancellationWhileReadingTheEditorStopsTheWarmup() {
    warmFailure = CancellationException("closing")
    assertFailsWith<CancellationException> { warmup() }
    assertTrue(model.warmups.isEmpty())
  }

  @Test
  fun warmupWithoutAnEditorUsesTheStandIn() {
    assertTrue(warmup())
    val used = model.warmPrompts.single()
    assertEquals("def warmup(", used.prefix)
    assertEquals("):\n  pass\n", used.suffix)
    assertEquals(listOf("x = 1"), used.history.map { it.text })
  }

  @Test
  fun warmupUsesTheConfig() {
    assertTrue(warmup { maxTokens = 3 })
    assertEquals(listOf("ready: qwen2.5-coder-1.5b is warmed up"), shown)
    assertEquals(3, model.warmups.single().maxTokens)
    assertTrue(notices.isEmpty())
  }

  @Test
  fun warmupFailureIsAnnouncedAndLaterRecoveryToo() {
    model.warmupAnswer = { throw Comp1337Exception("no server") }
    assertFalse(warmup())
    assertEquals(listOf("no server"), messages())
    model.warmupAnswer = { true }
    assertTrue(warmup())
    assertEquals(
      listOf(
        "no server",
        "Model server is answering again (was: no server)",
      ),
      messages(),
    )
  }

  @Test
  fun warmupAlreadyDoneIsNotASuccess() {
    model.warmupAnswer = { throw Comp1337Exception("no server") }
    warmup()
    model.warmupAnswer = { false }
    assertFalse(warmup())
    assertEquals(listOf("no server"), messages())
    assertEquals(listOf("error: no server"), shown)
  }

  @Test
  fun repeatedWarmupFailuresAreAnnouncedOnce() {
    model.warmupAnswer = { throw Comp1337Exception("no server") }
    assertFalse(warmup())
    assertFalse(warmup())
    assertEquals(listOf("no server"), messages())
    assertEquals(2, model.warmups.size)
  }

  @Test
  fun warmupWithInvalidSettingsIsAnnounced() {
    assertFalse(warmup { maxTokens = 0 })
    assertEquals(
      listOf("Max tokens is 0; must be in 1..1024"),
      messages(),
    )
    assertTrue(model.warmups.isEmpty())
  }

  @Test
  fun cancellationDuringWarmupIsNeverSwallowed() {
    model.warmupAnswer = { throw CancellationException("closing") }
    assertFailsWith<CancellationException> { warmup() }
    assertTrue(notices.isEmpty())
  }
}
