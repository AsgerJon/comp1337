package com.asgerjon.comp1337

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.net.InetAddress
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Throws stupid input at everything a user, a file or a model server
 * can reach, [Fuzz.CASES] times each. Whatever comes in, the answer
 * must be a result or a [Comp1337Exception] (which the IDE shows as a
 * notice), never another exception, and the history must stay whole.
 *
 * Every test has its own fixed seed, so a run is repeatable; a failure
 * names the case and spells out the input. A longer hunt:
 * `COMP1337_FUZZ=200000 ./gradlew test --tests '*FuzzTest'`.
 */
class FuzzTest {
  @TempDir
  lateinit var dir: Path

  private fun each(seed: Long, body: (Fuzz, Int) -> Unit) {
    val fuzz = Fuzz(seed)
    for (case in 0 until Fuzz.CASES) body(fuzz, case)
  }

  /**
   * The result of [block], or null if it refused with a
   * [Comp1337Exception]. Anything else thrown fails the test with
   * [what] was tried.
   */
  private fun <T> tried(what: () -> String, block: () -> T): T? {
    try {
      return block()
    } catch (e: Comp1337Exception) {
      return null
    } catch (e: Throwable) {
      throw AssertionError("Blew up on ${what()}", e)
    }
  }

  private fun idOrJunk(fuzz: Fuzz, ids: List<String>): String =
    if (fuzz.chance(70)) fuzz.pick(ids) else fuzz.text(8)

  /** Settings as a broken settings file or a wild user could leave them. */
  private fun wild(fuzz: Fuzz): Comp1337Settings.State = settings {
    if (fuzz.chance(20)) enabled = fuzz.chance(50)
    if (fuzz.chance(40)) mode = idOrJunk(fuzz, ServerMode.ids)
    if (fuzz.chance(30)) managedModel = idOrJunk(fuzz, ManagedModel.ids)
    if (fuzz.chance(30)) backend = idOrJunk(fuzz, Backend.ids)
    if (fuzz.chance(30)) fimTemplate = idOrJunk(fuzz, FimTemplate.ids)
    if (fuzz.chance(50)) endpoint = fuzz.endpoint()
    if (fuzz.chance(30)) model = fuzz.text(10)
    if (fuzz.chance(15)) historyChars = fuzz.number()
    if (fuzz.chance(15)) keepSeconds = fuzz.number()
    if (fuzz.chance(15)) maxTokens = fuzz.number()
    if (fuzz.chance(15)) prefixChars = fuzz.number()
    if (fuzz.chance(15)) suffixChars = fuzz.number()
    if (fuzz.chance(15)) timeoutMs = fuzz.number()
    if (fuzz.chance(15)) debounceMs = fuzz.number()
  }

  /** Fails unless [endpoint] can only ever reach this machine. */
  private fun assertLoopback(endpoint: String, fuzz: Fuzz) {
    val shown = fuzz.show(endpoint)
    val host = URI(endpoint.trim()).host.removeSurrounding("[", "]")
    if (host.equals("localhost", ignoreCase = true)) return
    val literal = host.contains(':') ||
      Regex("\\d{1,3}(\\.\\d{1,3}){3}").matches(host)
    assertTrue(literal, "Accepted a host name in $shown")
    assertTrue(
      InetAddress.getByName(host).isLoopbackAddress,
      "Accepted an address off this machine in $shown",
    )
  }

  @Test
  fun settingsAreAcceptedOrRefusedAndNothingElse() {
    each(1) { fuzz, case ->
      val s = wild(fuzz)
      val what = { "settings #$case with endpoint ${fuzz.show(s.endpoint)}" }
      val config = tried(what) { CompletionConfig.from(s) } ?: return@each
      assertTrue(config.maxTokens in CompletionConfig.MAX_TOKENS_RANGE)
      assertTrue(config.timeoutMs in CompletionConfig.TIMEOUT_MS_RANGE)
      assertTrue(config.debounceMs in CompletionConfig.DEBOUNCE_MS_RANGE)
      assertTrue(config.prefixChars in CompletionConfig.PREFIX_CHARS_RANGE)
      assertTrue(config.suffixChars in CompletionConfig.SUFFIX_CHARS_RANGE)
      assertTrue(config.keepSeconds in CompletionConfig.KEEP_SECONDS_RANGE)
      assertTrue(config.historyChars in CompletionConfig.HISTORY_CHARS_RANGE)
      assertTrue(config.historyBudget > 0, what())
      if (config.mode == ServerMode.EXTERNAL) {
        assertLoopback(s.endpoint, fuzz)
      }
    }
  }

  @Test
  fun anAcceptedEndpointNeverLeavesThisMachine() {
    each(2) { fuzz, case ->
      val typed = fuzz.endpoint()
      val what = { "endpoint #$case ${fuzz.show(typed)}" }
      val problem = tried(what) {
        CompletionConfig.endpointProblem(typed) ?: ""
      }
      assertNotNull(problem, what())
      if (problem.isEmpty()) assertLoopback(typed, fuzz)
    }
  }

  @Test
  fun aTokenIsVisibleAsciiOrRefused() {
    each(3) { fuzz, case ->
      val token = if (fuzz.chance(50)) fuzz.text(12) else fuzz.pick(TOKENS)
      var plain = true
      for (c in token) {
        if (c < '!' || c > '~') plain = false
      }
      val what = { "token #$case ${fuzz.show(token)}" }
      val problem = tried(what) { CompletionConfig.apiKeyProblem(token) }
      assertEquals(plain, problem == null, what())
    }
  }

  private fun reply(backend: Backend, said: String, limit: String): String {
    if (backend == Backend.LLAMACPP) {
      val o = JsonObject()
      o.addProperty("content", said)
      o.addProperty("stop_type", limit)
      return o.toString()
    }
    val choice = JsonObject()
    choice.addProperty("text", said)
    choice.addProperty("finish_reason", limit)
    val choices = JsonArray()
    choices.add(choice)
    val o = JsonObject()
    o.add("choices", choices)
    return o.toString()
  }

  @Test
  fun aServerReplyIsUnderstoodOrRefused() {
    each(4) { fuzz, case ->
      val backend = fuzz.pick(Backend.entries)
      val said = fuzz.text(40)
      val limit = fuzz.pick(listOf("length", "limit", "stop", "eos", ""))
      val good = reply(backend, said, limit)
      val kind = fuzz.int(4)
      val sent = when (kind) {
        0 -> good
        1 -> fuzz.mangled(good)
        2 -> fuzz.json(4).toString()
        else -> fuzz.text(60)
      }
      val what = { "${backend.id} reply #$case ${fuzz.show(sent)}" }
      val got = tried(what) { ModelProtocol.parse(backend, sent) }
      if (kind == 0) {
        assertNotNull(got, what())
        assertEquals(said, got.text, what())
        val cut = if (backend == Backend.OPENAI) "length" else "limit"
        assertEquals(limit == cut, got.truncated, what())
      }
    }
  }

  private fun words(fuzz: Fuzz): String =
    if (fuzz.chance(50)) fuzz.code(4) else fuzz.text(40)

  private fun label(fuzz: Fuzz): FeedbackLabel =
    fuzz.pick(FeedbackLabel.entries)

  /** One line of a history file, right or nearly right. */
  private fun entryLine(fuzz: Fuzz): String {
    val o = JsonObject()
    o.addProperty("time", fuzz.text(12))
    val known = fuzz.chance(90)
    o.addProperty("label", if (known) label(fuzz).id else fuzz.text(6))
    o.addProperty("file", fuzz.text(8))
    o.addProperty("model", fuzz.text(8))
    o.addProperty("before", words(fuzz))
    o.addProperty("suggestion", words(fuzz))
    if (fuzz.chance(95)) o.addProperty("after", words(fuzz))
    return o.toString()
  }

  /** A file someone might try to import, as bytes. */
  private fun historyFile(fuzz: Fuzz): ByteArray {
    if (fuzz.chance(5)) {
      return ByteArray(fuzz.int(40)) { fuzz.int(256).toByte() }
    }
    val text = StringBuilder()
    for (line in 0 until fuzz.int(6)) {
      when (fuzz.int(10)) {
        0 -> text.append(fuzz.text(30))
        1 -> text.append("  ")
        2, 3 -> text.append(fuzz.mangled(entryLine(fuzz)))
        else -> text.append(entryLine(fuzz))
      }
      text.append(if (fuzz.chance(10)) "\r\n" else "\n")
    }
    return text.toString().toByteArray(StandardCharsets.UTF_8)
  }

  private fun fields(entry: FeedbackEntry): List<String> = listOf(
    entry.time,
    entry.label.id,
    entry.file,
    entry.model,
    entry.before,
    entry.suggestion,
    entry.after,
  )

  private val path: Path get() = dir.resolve("h").resolve("history.jsonl")
  private val legacy: Path get() = dir.resolve("h").resolve("old.jsonl")

  private fun bytes(file: Path): ByteArray? =
    if (Files.exists(file)) Files.readAllBytes(file) else null

  /** Fails unless a fresh start would read exactly what [log] holds. */
  private fun assertOnDisk(log: FeedbackLog, what: () -> String) {
    val fresh = tried(what) { FeedbackLog(path, legacy) { "x" }.entries() }
    assertNotNull(fresh, "The history can no longer be read after ${what()}")
    assertEquals(log.entries().map(::fields), fresh.map(::fields), what())
  }

  @Test
  fun aHistoryFileIsImportedWholeOrNotAtAll() {
    val log = FeedbackLog(path, legacy) { "now" }
    log.record(FeedbackLabel.ACCEPTED, "seed.py", "m", "b", "seed", "a")
    val file = dir.resolve("in.jsonl")
    each(5) { fuzz, case ->
      val content = historyFile(fuzz)
      Files.write(file, content)
      val what = {
        "import #$case of " +
          fuzz.show(String(content, StandardCharsets.ISO_8859_1))
      }
      val before = log.entries()
      val disk = bytes(path)
      val added = tried(what) { log.importFrom(file) }
      if (added == null) {
        assertEquals(before, log.entries(), what())
        assertContentEquals(disk, bytes(path), what())
      } else {
        assertEquals(before.size + added, log.entries().size, what())
        assertEquals(before, log.entries().take(before.size), what())
      }
      assertOnDisk(log, what)
      if (log.entries().size > 30) log.remove(log.entries().drop(5))
    }
  }

  @Test
  fun aBrokenHistoryFileIsRefusedAndCanBeStartedOver() {
    each(6) { fuzz, case ->
      Files.createDirectories(path.parent)
      val content = historyFile(fuzz)
      Files.write(path, content)
      val what = {
        "history file #$case " +
          fuzz.show(String(content, StandardCharsets.ISO_8859_1))
      }
      val log = FeedbackLog(path, legacy) { "now" }
      val read = tried(what) { log.entries() }
      if (read == null) {
        assertContentEquals(content, bytes(path), what())
        log.forget()
        assertTrue(log.entries().isEmpty(), what())
        assertFalse(Files.exists(path), what())
      }
    }
  }

  @Test
  fun theHistorySurvivesAnySequenceOfChanges() {
    val log = FeedbackLog(path, legacy) { "now" }
    val out = dir.resolve("out.jsonl")
    val stranger =
      FeedbackEntry("t", FeedbackLabel.ACCEPTED, "f", "m", "b", "s", "a")
    each(7) { fuzz, case ->
      val before = log.entries()
      val disk = bytes(path)
      val move = fuzz.int(8)
      val what = { "history change #$case, move $move" }
      val done = tried(what) {
        when (move) {
          0, 1, 2 -> log.record(
            label(fuzz),
            fuzz.text(8),
            fuzz.text(8),
            words(fuzz),
            words(fuzz),
            words(fuzz),
          )
          3 -> if (before.isNotEmpty()) {
            log.replace(
              fuzz.pick(before),
              label(fuzz),
              words(fuzz),
              words(fuzz),
              words(fuzz),
            )
          }
          4 -> log.remove(before.filter { fuzz.chance(30) } + stranger)
          5 -> {
            log.exportTo(out)
            assertEquals(0, log.importFrom(out), what())
          }
          6 -> if (before.size > 25) log.forget()
          else -> log.entries()
        }
        true
      }
      if (done == null) {
        assertEquals(before, log.entries(), what())
        assertContentEquals(disk, bytes(path), what())
      }
      assertOnDisk(log, what)
    }
  }

  @Test
  fun theCodeAroundTheCaretStaysInsideTheText() {
    each(8) { fuzz, case ->
      val text = fuzz.code(6) + fuzz.text(30)
      val inside = fuzz.chance(80)
      val caret = if (inside) fuzz.int(text.length + 1) else fuzz.number()
      val config = config {
        prefixChars = fuzz.int(60)
        suffixChars = fuzz.int(60)
      }
      val what = { "caret #$case at $caret in ${fuzz.show(text)}" }
      val window = tried(what) { CaretWindow.around(text, caret, config) }
        ?: return@each
      assertTrue(text.substring(0, caret).endsWith(window.prefix), what())
      assertTrue(text.substring(caret).startsWith(window.suffix), what())
      assertTrue(window.prefix.length <= config.prefixChars, what())
      assertTrue(window.suffix.length <= config.suffixChars, what())
    }
  }

  @Test
  fun aCleanedSuggestionIsTheStartOfWhatTheModelWrote() {
    each(9) { fuzz, case ->
      val raw = fuzz.code(5) + fuzz.text(20)
      val suffix = fuzz.text(10) + fuzz.code(4)
      val what = {
        "cleaning #$case ${fuzz.show(raw)} before ${fuzz.show(suffix)}"
      }
      val shown = tried(what) { CompletionCleaner.clean(raw, suffix) }
      assertNotNull(shown, what())
      assertEquals(shown.trimEnd(), shown, what())
      assertTrue(raw.startsWith(shown), what())
    }
  }

  @Test
  fun cuttingAtTheScopeOnlyShortens() {
    each(10) { fuzz, case ->
      val before = fuzz.code(4)
      val completion = fuzz.code(4) + fuzz.text(15)
      val after = fuzz.code(4) + "\n"
      val text = before + completion + after
      val caret = before.length
      val spans = ArrayList<Pair<Int, Int>>()
      for (span in 0 until fuzz.int(4)) {
        val start = fuzz.int(caret + 1)
        val stop = caret + 1 + fuzz.int(text.length - caret)
        spans.add(start to stop)
      }
      val what = { "scope cut #$case of ${fuzz.show(completion)} in $spans" }
      val cut = tried(what) { ScopeCut.cut(completion, text, caret, spans) }
      assertNotNull(cut, what())
      assertTrue(completion.startsWith(cut), what())
    }
  }

  @Test
  fun theHistoryShownToTheModelFitsItsBudget() {
    val library = HistoryLibrary()
    var kept = listOf<FeedbackEntry>()
    each(11) { fuzz, case ->
      // Grow, shrink and edit the list as the settings page lets a
      // user do between two requests.
      kept = when (fuzz.int(8)) {
        0 -> kept.drop(fuzz.int(kept.size + 1))
        1 -> kept.filter { fuzz.chance(70) }
        2 -> listOf()
        3 -> kept.map { if (fuzz.chance(20)) entry(fuzz) else it }
        else -> kept + entry(fuzz)
      }
      val budget = fuzz.pick(listOf(1_000, 1_500, 4_000, 60_000, 300_000))
      val what = { "history #$case: ${kept.size} kept, budget $budget" }
      val files = tried(what) { library.files(kept, budget) }
      assertNotNull(files, what())
      assertTrue(files.sumOf { it.text.length } <= budget, what())
      assertEquals(
        kept.takeLast(files.size).map { HistoryLibrary.text(it) },
        files.map { it.text },
        what(),
      )
    }
  }

  private fun entry(fuzz: Fuzz): FeedbackEntry = FeedbackEntry(
    "t",
    FeedbackLabel.ACCEPTED,
    fuzz.text(8),
    "m",
    fuzz.text(fuzz.pick(listOf(0, 40, 400, 2_000))),
    fuzz.text(fuzz.pick(listOf(0, 40, 400, 2_000))),
    fuzz.text(fuzz.pick(listOf(0, 40, 400))),
  )

  @Test
  fun everyRequestIsValidJsonHoldingTheCode() {
    each(12) { fuzz, case ->
      val files = ArrayList<HistoryFile>()
      for (file in 0 until fuzz.int(3)) {
        files.add(HistoryFile(fuzz.text(8), words(fuzz)))
      }
      val prompt = Prompt(words(fuzz), words(fuzz), files)
      val config = config {
        mode = "external"
        backend = fuzz.pick(Backend.ids)
        fimTemplate = fuzz.pick(FimTemplate.ids)
      }
      val what = { "request #$case for ${fuzz.show(prompt.prefix)}" }
      val sent = tried(what) {
        JsonParser.parseString(ModelProtocol.body(prompt, config).toString())
      }
      assertNotNull(sent, what())
      val body = sent.asJsonObject
      if (config.backend == Backend.LLAMACPP) {
        assertEquals(prompt.prefix, body.get("input_prefix").asString)
        assertEquals(prompt.suffix, body.get("input_suffix").asString)
      } else {
        val written = body.get("prompt").asString
        assertTrue(written.contains(prompt.prefix), what())
        assertTrue(written.contains(prompt.suffix), what())
      }
    }
  }

  @Test
  fun theHistoryListCanShowAnyEntry() {
    each(13) { fuzz, case ->
      val time = when (fuzz.int(4)) {
        0 -> fuzz.text(20)
        1 -> fuzz.pick(TIMES)
        2 -> fuzz.mangled("2026-12-04T09:03:19.163Z")
        else -> Instant.ofEpochSecond(fuzz.size() / 4096).toString()
      }
      val zone = ZoneId.of(fuzz.pick(ZONES))
      val what = { "time #$case ${fuzz.show(time)} in $zone" }
      assertNotNull(tried(what) { HistoryView.time(time, zone) }, what())
      val suggestion = fuzz.code(4) + fuzz.text(20)
      val line = tried(what) { HistoryView.summary(suggestion) }
      assertNotNull(line, fuzz.show(suggestion))
      assertFalse(line.contains('\n'), fuzz.show(suggestion))
      assertFalse(line.contains('\r'), fuzz.show(suggestion))
    }
  }

  @Test
  fun theEngineAnswersOrStaysQuietButNeverThrows() {
    val model = FakeModel(false)
    val engine = CompletionEngine(
      model,
      { listOf(HistoryFile("kept_1.py", "x = 1")) },
      HealthTracker(3),
      {},
      {},
      StatusBoard(),
      { 0 },
    ) { 0L }
    each(14) { fuzz, case ->
      val s = wild(fuzz)
      val text = fuzz.code(5) + fuzz.text(30)
      val caret = fuzz.int(text.length + 1)
      val said = fuzz.code(4) + fuzz.text(30)
      val reason = fuzz.text(20)
      model.truncated = fuzz.chance(30)
      model.answer = when (fuzz.int(6)) {
        0 -> { { null } }
        1 -> { { throw Comp1337Exception(reason) } }
        else -> { { said } }
      }
      val what = {
        "typing #$case at $caret in ${fuzz.show(text)}, the model " +
          "saying ${fuzz.show(said)}"
      }
      val shown = tried(what) {
        runBlocking {
          engine.suggest(
            s,
            fuzz.chance(50),
            { CaretWindow.around(text, caret, it) },
          ) { it }
        }
      }
      assertNotNull(shown, what())
      assertEquals(shown.trimEnd(), shown, what())
    }
  }

  @Test
  fun anySizeReadsAsANumberAndAUnit() {
    val shape = Regex("\\d+ bytes|\\d+(\\.\\d)? (kB|MB|GB)")
    each(15) { fuzz, case ->
      val bytes = fuzz.size()
      val text = tried({ "size #$case $bytes" }) { ByteSize.text(bytes) }
      assertNotNull(text)
      assertTrue(shape.matches(text), "$bytes reads as $text")
      assertNotNull(
        tried({ "progress #$case" }) { ByteSize.progress(bytes, bytes) }
      )
    }
  }

  @Test
  fun anEntryIsOneLineOfWhatWasAccepted() {
    each(16) { fuzz, case ->
      val inserted = fuzz.code(4) + fuzz.text(20)
      val what = { "entry #$case of ${fuzz.show(inserted)}" }
      val length = tried(what) { EntryCut.length(inserted) }
      assertNotNull(length, what())
      assertTrue(length in 0..inserted.length, what())
      val entry = inserted.take(length)
      assertEquals(inserted.isBlank(), entry.isEmpty(), what())
      assertFalse('\n' in entry.trimStart(), what())
      val rest = inserted.drop(length)
      val whole = entry.isEmpty() || rest.isEmpty() || rest[0] == '\n'
      assertTrue(whole, what())
      assertNotNull(tried(what) { EntryCut.goesOn(inserted) }, what())
    }
  }

  private companion object {
    val TOKENS = listOf(
      "", "sk-123", "a b", "tab\there", "line\nbreak", "café",
      "~!~", " ", "\u007f", "x\u0000y", "Bearer x",
    )
    val TIMES = listOf(
      "+1000000000-12-31T23:59:59.999999999Z",
      "-1000000000-01-01T00:00:00Z",
      "+999999999-12-31T23:59:59Z",
      "-999999999-01-01T00:00:00Z",
      "0000-01-01T00:00:00Z",
      "9999-12-31T23:59:59Z",
      "+10000-01-01T00:00:00Z",
      "1970-01-01T00:00:00Z",
      "2026-02-30T00:00:00Z",
      "2026-12-04T24:00:00Z",
      "2026-12-04T09:03:19+01:00",
      "",
    )
    val ZONES = listOf(
      "UTC", "Europe/Copenhagen", "Pacific/Kiritimati", "Pacific/Niue",
      "Asia/Kathmandu", "+18:00", "-18:00",
    )
  }
}
