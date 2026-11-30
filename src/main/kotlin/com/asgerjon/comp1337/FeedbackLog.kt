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
 * The user's history: one JSON line per accepted or undone suggestion
 * in [path], with the code around it. It stays on this machine.
 *
 * The file is read once, on first use; afterwards this object is the
 * only writer. A line that is not an entry raises with
 * [Fix.DELETE_FEEDBACK] instead of being skipped. Older versions kept
 * the history in [legacy]; the first read moves that file to [path]
 * unless [path] already exists.
 */
class FeedbackLog(
  private val path: Path,
  private val legacy: Path,
  private val now: () -> String,
) {
  private var entries: MutableList<FeedbackEntry>? = null

  /** Every example so far, oldest first. */
  @Synchronized
  fun entries(): List<FeedbackEntry> = loaded().toList()

  /** The accepted examples, oldest first. */
  @Synchronized
  fun accepted(): List<FeedbackEntry> {
    val found = mutableListOf<FeedbackEntry>()
    for (entry in loaded()) {
      if (entry.label == FeedbackLabel.ACCEPTED) found.add(entry)
    }
    return found
  }

  /** How many examples carry [label]. */
  @Synchronized
  fun count(label: FeedbackLabel): Int {
    var found = 0
    for (entry in loaded()) {
      if (entry.label == label) found += 1
    }
    return found
  }

  /** Appends one example. */
  @Synchronized
  fun record(
    label: FeedbackLabel,
    file: String,
    model: String,
    before: String,
    suggestion: String,
    after: String,
  ): FeedbackEntry {
    val entry =
      FeedbackEntry(now(), label, file, model, before, suggestion, after)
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
      throw Comp1337Exception("Cannot write history $path: $e", e)
    }
    known.add(entry)
    return entry
  }

  /** Deletes the history, including a file older versions kept. */
  @Synchronized
  fun forget() {
    Files.deleteIfExists(path)
    Files.deleteIfExists(legacy)
    entries = mutableListOf()
  }

  private fun loaded(): MutableList<FeedbackEntry> {
    val cached = entries
    if (cached != null) return cached
    val read = read()
    entries = read
    return read
  }

  private fun read(): MutableList<FeedbackEntry> {
    adopt()
    val read = mutableListOf<FeedbackEntry>()
    if (!Files.isRegularFile(path)) return read
    val lines = try {
      Files.readAllLines(path, StandardCharsets.UTF_8)
    } catch (e: IOException) {
      throw Comp1337Exception(
        "Cannot read history $path: $e",
        e,
        Fix.DELETE_FEEDBACK,
      )
    }
    for ((index, line) in lines.withIndex()) {
      if (line.isBlank()) continue
      read.add(parse(line, index + 1))
    }
    return read
  }

  /** Moves the history of an older version to [path] if only it exists. */
  private fun adopt() {
    if (!Files.isRegularFile(legacy) || Files.exists(path)) return
    try {
      Files.move(legacy, path)
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot move history $legacy to $path: $e", e)
    }
  }

  private fun parse(line: String, number: Int): FeedbackEntry {
    val root = try {
      JsonParser.parseString(line)
    } catch (e: Exception) {
      throw corrupt(number)
    }
    if (!root.isJsonObject) throw corrupt(number)
    val o = root.asJsonObject
    val label = FeedbackLabel.fromId(text(o, "label", number))
      ?: throw corrupt(number)
    return FeedbackEntry(
      text(o, "time", number),
      label,
      text(o, "file", number),
      text(o, "model", number),
      text(o, "before", number),
      text(o, "suggestion", number),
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
    "Line $number of $path is not a history entry; delete the " +
      "history to start over",
    null,
    Fix.DELETE_FEEDBACK,
  )

  private companion object {
    fun json(entry: FeedbackEntry): String = JsonObject().apply {
      addProperty("time", entry.time)
      addProperty("label", entry.label.id)
      addProperty("file", entry.file)
      addProperty("model", entry.model)
      addProperty("before", entry.before)
      addProperty("suggestion", entry.suggestion)
      addProperty("after", entry.after)
    }.toString()
  }
}
