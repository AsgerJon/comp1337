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
  private var window: CaretWindow? =
    CaretWindow("pre", ")\nnext", "mod.py")
  private val styleAsks = mutableListOf<Pair<String, Int>>()
  private var styleFailure: Comp1337Exception? = null

  private suspend fun pause() {
    if (suspending) yield()
  }

  private val engine = CompletionEngine(
    model,
    { before, count ->
      styleAsks += before to count
      styleFailure?.let { throw it }
      listOf("ex1", "ex2")
    },
    HealthTracker(2),
    { notices += it },
    {
      sleeps += it
      pause()
      sleepFailure?.let { failure -> throw failure }
    },
  )

  private fun suggest(
    direct: Boolean = false,
    block: Comp1337Settings.State.() -> Unit = {},
  ): String = runBlocking {
    engine.suggest(settings(block), direct) {
      reads += it
      pause()
      readFailure?.let { failure -> throw failure }
      window
    }
  }

  private fun warmup(
    block: Comp1337Settings.State.() -> Unit = {},
  ): Boolean = runBlocking { engine.warmup(settings(block)) }

  private fun messages(): List<String> = notices.map { it.message }

  @Test
  fun disabledDoesNothing() {
    assertEquals("", suggest { enabled = false })
    assertTrue(sleeps.isEmpty())
    assertTrue(reads.isEmpty())
    assertTrue(model.calls.isEmpty())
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
    assertEquals(1, reads.size)
    assertTrue(model.calls.isEmpty())
    assertTrue(notices.isEmpty())
  }

  @Test
  fun answerIsCleanedAgainstTheSuffix() {
    model.answer = { "foo)  " }
    assertEquals("foo", suggest { maxTokens = 5 })
    val call = model.calls.single()
    assertEquals("pre", call.prompt.prefix)
    assertEquals(")\nnext", call.prompt.suffix)
    assertEquals("mod.py", call.prompt.fileName)
    assertEquals(listOf("ex1", "ex2"), call.prompt.examples)
    assertEquals(listOf("pre" to 3), styleAsks)
    assertSame(reads.single(), call.config)
    assertEquals(5, call.config.maxTokens)
    assertTrue(notices.isEmpty())
  }

  @Test
  fun styleExamplesFollowTheSettings() {
    model.answer = { "x" }
    suggest { styleExamples = 5 }
    assertEquals(listOf("pre" to 5), styleAsks)
    suggest { learnStyle = false }
    assertEquals(1, styleAsks.size)
    assertEquals(listOf<String>(), model.calls.last().prompt.examples)
  }

  @Test
  fun styleMemoryFailuresAreAnnounced() {
    styleFailure = Comp1337Exception("bad memory", null, Fix.FORGET_STYLE)
    assertEquals("", suggest())
    assertTrue(model.calls.isEmpty())
    assertSame(Fix.FORGET_STYLE, notices.single().fix)
  }

  @Test
  fun timeoutsGiveNothingAndAreAnnouncedAtTheThreshold() {
    model.answer = { null }
    assertEquals("", suggest { timeoutMs = 700 })
    assertTrue(notices.isEmpty())
    assertEquals("", suggest { timeoutMs = 700 })
    assertEquals(1, notices.size)
    assertTrue(messages().single().contains("within 700 ms"))
  }

  @Test
  fun modelFailuresAreAnnounced() {
    model.answer = { throw Comp1337Exception("boom") }
    assertEquals("", suggest())
    assertEquals(listOf("boom"), messages())
    assertTrue(notices.single().isProblem)
  }

  @Test
  fun failureFixesReachTheNotice() {
    model.answer = {
      throw Comp1337Exception("missing", null, Fix.INSTALL_MANAGED)
    }
    assertEquals("", suggest())
    assertSame(Fix.INSTALL_MANAGED, notices.single().fix)
  }

  @Test
  fun warmupFailureFixesReachTheNotice() {
    model.warmupAnswer = {
      throw Comp1337Exception("missing", null, Fix.INSTALL_MANAGED)
    }
    assertFalse(warmup())
    assertSame(Fix.INSTALL_MANAGED, notices.single().fix)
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
  fun cancellationDuringTheModelCallIsNeverSwallowed() {
    model.answer = { throw CancellationException("stale") }
    assertFailsWith<CancellationException> { suggest() }
    assertTrue(notices.isEmpty())
  }

  @Test
  fun warmupSkippedWhenDisabled() {
    assertFalse(warmup { enabled = false })
    assertTrue(model.warmups.isEmpty())
    assertTrue(notices.isEmpty())
  }

  @Test
  fun warmupUsesTheConfig() {
    assertTrue(warmup { maxTokens = 3 })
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
