package com.asgerjon.comp1337

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * The user's history: one JSON line per accepted or undone suggestion
 * in [path], with the code around it. It stays on this machine unless
 * the user exports it.
 *
 * The file is read once, on first use; afterwards this object is the
 * only writer. A line that is not an entry raises with
 * [Fix.DELETE_FEEDBACK] instead of being skipped. Older versions kept
 * the history in [legacy]; the first read moves that file to [path]
 * unless [path] already exists.
 *
 * Entries have no id: [remove] and [replace] take the very objects that
 * [entries] returned.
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

  /** Bytes the history file takes on disk. */
  fun bytes(): Long = path.toFile().length()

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

  /** Deletes [gone] and returns how many of them were in the history. */
  @Synchronized
  fun remove(gone: Collection<FeedbackEntry>): Int {
    val kept = mutableListOf<FeedbackEntry>()
    var removed = 0
    for (entry in loaded()) {
      if (gone.contains(entry)) removed += 1 else kept.add(entry)
    }
    if (removed > 0) save(kept)
    return removed
  }

  /**
   * Puts an entry with [label] and these texts in the place of [old],
   * keeping its time, file and model, and returns it. Raises if [old]
   * is not in the history any more.
   */
  @Synchronized
  fun replace(
    old: FeedbackEntry,
    label: FeedbackLabel,
    before: String,
    suggestion: String,
    after: String,
  ): FeedbackEntry {
    val next = loaded().toMutableList()
    val index = next.indexOf(old)
    if (index < 0) {
      throw Comp1337Exception("That entry is no longer in the history")
    }
    val fresh = FeedbackEntry(
      old.time,
      label,
      old.file,
      old.model,
      before,
      suggestion,
      after,
    )
    next[index] = fresh
    save(next)
    return fresh
  }

  /**
   * Writes every entry to [to], in the format of the history file, and
   * returns how many there were.
   */
  @Synchronized
  fun exportTo(to: Path): Int {
    val known = loaded()
    try {
      Files.writeString(to, text(known), StandardCharsets.UTF_8)
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot write $to: $e", e)
    }
    return known.size
  }

  /**
   * Adds the entries of [from], a file as [exportTo] writes it, after
   * those already here, as the newest. Entries that are already here
   * are skipped. Returns how many were added. A line that is not an
   * entry raises, and then nothing is imported.
   */
  @Synchronized
  fun importFrom(from: Path): Int {
    val known = loaded()
    val lines = try {
      Files.readAllLines(from, StandardCharsets.UTF_8)
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot read $from: $e", e)
    }
    val seen = HashSet<List<String>>()
    for (entry in known) seen.add(fields(entry))
    val next = known.toMutableList()
    for ((index, line) in lines.withIndex()) {
      if (line.isBlank()) continue
      val entry = parse(line) ?: throw Comp1337Exception(
        "Line ${index + 1} of $from is not a history entry; nothing " +
          "was imported"
      )
      if (seen.add(fields(entry))) next.add(entry)
    }
    val added = next.size - known.size
    if (added > 0) save(next)
    return added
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
      val entry = parse(line) ?: throw Comp1337Exception(
        "Line ${index + 1} of $path is not a history entry; delete " +
          "the history to start over",
        null,
        Fix.DELETE_FEEDBACK,
      )
      read.add(entry)
    }
    return read
  }

  /**
   * Writes [list] as the whole history: to a sibling file first, which
   * then replaces [path] in one step, so a crash leaves the old history.
   */
  private fun save(list: MutableList<FeedbackEntry>) {
    val partial = path.resolveSibling(path.fileName.toString() + ".partial")
    try {
      Files.createDirectories(path.parent)
      Files.writeString(partial, text(list), StandardCharsets.UTF_8)
      Files.move(
        partial,
        path,
        StandardCopyOption.REPLACE_EXISTING,
        StandardCopyOption.ATOMIC_MOVE,
      )
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot write history $path: $e", e)
    }
    entries = list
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

  private companion object {
    /** The fields of a stored entry, in the order of [fields]. */
    val KEYS = listOf(
      "time", "label", "file", "model", "before", "suggestion", "after",
    )

    fun fields(entry: FeedbackEntry): List<String> = listOf(
      entry.time,
      entry.label.id,
      entry.file,
      entry.model,
      entry.before,
      entry.suggestion,
      entry.after,
    )

    fun json(entry: FeedbackEntry): String {
      val line = JsonObject()
      val values = fields(entry)
      for ((index, key) in KEYS.withIndex()) {
        line.addProperty(key, values[index])
      }
      return line.toString()
    }

    fun text(list: List<FeedbackEntry>): String {
      val text = StringBuilder()
      for (entry in list) text.append(json(entry)).append('\n')
      return text.toString()
    }

    /** The entry [line] holds, or null if it is anything else. */
    fun parse(line: String): FeedbackEntry? {
      val root = try {
        JsonParser.parseString(line)
      } catch (e: Exception) {
        return null
      }
      if (!root.isJsonObject) return null
      val texts = mutableListOf<String>()
      for (key in KEYS) {
        val value = root.asJsonObject.get(key)
        if (value == null || !value.isJsonPrimitive) return null
        if (!value.asJsonPrimitive.isString) return null
        texts.add(value.asString)
      }
      val label = FeedbackLabel.fromId(texts[1]) ?: return null
      return FeedbackEntry(
        texts[0],
        label,
        texts[2],
        texts[3],
        texts[4],
        texts[5],
        texts[6],
      )
    }
  }
}
