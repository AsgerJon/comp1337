package com.asgerjon.comp1337

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * Remembers what became of each accepted suggestion, one JSON line per
 * judgment in [path], and offers the kept ones most like the code at the
 * caret as examples for the next prompt. This is how comp1337 learns a
 * user's style: no training, just showing the model what was kept. The
 * file doubles as fine-tuning data, erased entries included.
 *
 * The file is read once, on first use; afterwards this object is the
 * only writer. A line that is not an entry raises with
 * [Fix.FORGET_STYLE] instead of being skipped.
 */
class StyleMemory(
  private val path: Path,
  private val now: () -> String,
) : StyleSource {
  private var entries: MutableList<StyleEntry>? = null

  /** Every judgment so far, oldest first. */
  @Synchronized
  fun entries(): List<StyleEntry> = loaded().toList()

  /** How many suggestions were kept. */
  @Synchronized
  fun countKept(): Int {
    var kept = 0
    for (entry in loaded()) {
      if (entry.outcome == StyleOutcome.KEPT) kept += 1
    }
    return kept
  }

  /** Appends a judgment as given; [StyleLedger] trims the code. */
  @Synchronized
  fun record(
    outcome: StyleOutcome,
    file: String,
    model: String,
    before: String,
    offered: String,
    kept: String,
    after: String,
  ): StyleEntry {
    val entry = StyleEntry(
      now(),
      outcome,
      file,
      model,
      before,
      offered,
      kept,
      after,
    )
    val known = loaded()
    try {
      Files.createDirectories(path.parent)
      Files.writeString(
        path,
        json(entry) + "\n",
        StandardCharsets.UTF_8,
        StandardOpenOption.CREATE,
        StandardOpenOption.APPEND,
      )
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot write style memory $path: $e", e)
    }
    known.add(entry)
    return entry
  }

  /** Deletes everything learned. */
  @Synchronized
  fun forget() {
    Files.deleteIfExists(path)
    entries = mutableListOf()
  }

  override fun examples(before: String, count: Int): List<String> {
    val shown = mutableListOf<String>()
    for (entry in findKept(before, count, BUDGET)) shown.add(show(entry))
    return shown
  }

  /**
   * At most [count] kept entries sharing words with the end of [before],
   * most alike first (newest first among equals), shown together in at
   * most [budget] characters.
   */
  @Synchronized
  fun findKept(before: String, count: Int, budget: Int): List<StyleEntry> {
    require(count >= 0) { "count must not be negative, got $count" }
    val here = words(before.takeLast(WINDOW))
    val scored = mutableListOf<Triple<Double, Int, StyleEntry>>()
    for ((index, entry) in loaded().withIndex()) {
      if (entry.outcome != StyleOutcome.KEPT) continue
      if (entry.kept.isBlank()) continue
      val theirs = words(entry.before.takeLast(WINDOW) + entry.kept)
      val shared = here.intersect(theirs).size
      if (shared == 0) continue
      val score = shared.toDouble() / here.union(theirs).size
      scored.add(Triple(score, index, entry))
    }
    scored.sortWith(
      compareByDescending<Triple<Double, Int, StyleEntry>> { it.first }
        .thenByDescending { it.second }
    )
    val chosen = mutableListOf<StyleEntry>()
    var used = 0
    for (candidate in scored) {
      val size = show(candidate.third).length
      if (chosen.size == count || used + size > budget) continue
      chosen.add(candidate.third)
      used += size
    }
    return chosen
  }

  private fun loaded(): MutableList<StyleEntry> {
    val cached = entries
    if (cached != null) return cached
    val read = read()
    entries = read
    return read
  }

  private fun read(): MutableList<StyleEntry> {
    val read = mutableListOf<StyleEntry>()
    if (!Files.isRegularFile(path)) return read
    val lines = try {
      Files.readAllLines(path, StandardCharsets.UTF_8)
    } catch (e: IOException) {
      throw Comp1337Exception(
        "Cannot read style memory $path: $e",
        e,
        Fix.FORGET_STYLE,
      )
    }
    for ((index, line) in lines.withIndex()) {
      if (line.isBlank()) continue
      read.add(parse(line, index + 1))
    }
    return read
  }

  private fun parse(line: String, number: Int): StyleEntry {
    val root = try {
      JsonParser.parseString(line)
    } catch (e: Exception) {
      throw corrupt(number)
    }
    if (!root.isJsonObject) throw corrupt(number)
    val o = root.asJsonObject
    val outcome = StyleOutcome.fromId(text(o, "outcome", number))
      ?: throw corrupt(number)
    return StyleEntry(
      text(o, "time", number),
      outcome,
      text(o, "file", number),
      text(o, "model", number),
      text(o, "before", number),
      text(o, "offered", number),
      text(o, "kept", number),
      text(o, "after", number),
    )
  }

  private fun text(o: JsonObject, key: String, number: Int): String {
    val value: JsonElement = o.get(key) ?: throw corrupt(number)
    if (!value.isJsonPrimitive || !value.asJsonPrimitive.isString) {
      throw corrupt(number)
    }
    return value.asString
  }

  private fun corrupt(number: Int) = Comp1337Exception(
    "Line $number of $path is not a style memory entry; forget the " +
      "learned style to start over",
    null,
    Fix.FORGET_STYLE,
  )

  companion object {
    /** Characters around a kept suggestion shown to the model. */
    const val SHOWN_BEFORE: Int = 800
    const val SHOWN_AFTER: Int = 300

    /** Characters before the caret compared for likeness. */
    const val WINDOW: Int = 600

    /** Characters of examples per prompt, all together. */
    const val BUDGET: Int = 2500

    private val WORD = Regex("[A-Za-z_]\\w*")

    /** The identifier-like words of [text]: names, numbers, keywords. */
    fun words(text: String): Set<String> {
      val found = mutableSetOf<String>()
      for (match in WORD.findAll(text)) found.add(match.value)
      return found
    }

    /** A kept entry as the model sees it: code, the kept text, code. */
    fun show(entry: StyleEntry): String =
      entry.before.takeLast(SHOWN_BEFORE) + entry.kept +
        entry.after.take(SHOWN_AFTER)

    private fun json(entry: StyleEntry): String = JsonObject().apply {
      addProperty("time", entry.time)
      addProperty("outcome", entry.outcome.id)
      addProperty("file", entry.file)
      addProperty("model", entry.model)
      addProperty("before", entry.before)
      addProperty("offered", entry.offered)
      addProperty("kept", entry.kept)
      addProperty("after", entry.after)
    }.toString()
  }
}
