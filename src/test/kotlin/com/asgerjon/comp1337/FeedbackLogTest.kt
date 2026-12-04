package com.asgerjon.comp1337

import com.google.gson.JsonParser
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FeedbackLogTest {
  @TempDir
  lateinit var dir: Path

  private var tick = 0
  private val path: Path get() = dir.resolve("sub/history.jsonl")
  private val legacy: Path get() = dir.resolve("sub/training-data.jsonl")

  private fun log() = FeedbackLog(path, legacy) {
    tick += 1
    "T$tick"
  }

  @Test
  fun labels() {
    assertEquals("accepted", FeedbackLabel.ACCEPTED.id)
    assertEquals("undone", FeedbackLabel.UNDONE.id)
    assertSame(FeedbackLabel.ACCEPTED, FeedbackLabel.fromId("accepted"))
    assertSame(FeedbackLabel.UNDONE, FeedbackLabel.fromId("undone"))
    assertNull(FeedbackLabel.fromId("Accepted"))
    assertEquals("Kept", FeedbackLabel.ACCEPTED.shown)
    assertEquals("Undone", FeedbackLabel.UNDONE.shown)
  }

  private fun kept(log: FeedbackLog, suggestion: String): FeedbackEntry =
    log.record(FeedbackLabel.ACCEPTED, "f.py", "m", "b", suggestion, "a")

  private val partial: Path
    get() = dir.resolve("sub/history.jsonl.partial")

  @Test
  fun theSizeOnDiskIsTheFiles() {
    val l = log()
    assertEquals(0, l.bytes())
    kept(l, "x")
    assertEquals(Files.size(path), l.bytes())
    assertTrue(l.bytes() > 0)
  }

  @Test
  fun removingDeletesExactlyTheGivenEntries() {
    val l = log()
    val a = kept(l, "a")
    val b = kept(l, "b")
    val c = kept(l, "c")
    val twin = FeedbackEntry(
      b.time, b.label, b.file, b.model, b.before, b.suggestion, b.after,
    )
    assertEquals(2, l.remove(listOf(a, c, twin)))
    assertSame(b, l.entries().single())
    assertEquals(listOf("b"), log().entries().map { it.suggestion })
    assertFalse(Files.exists(partial))
    assertEquals(0, l.remove(listOf(a)))
    assertEquals(1, l.remove(listOf(b)))
    assertTrue(log().entries().isEmpty())
    assertEquals("", Files.readString(path))
  }

  @Test
  fun removingNothingWritesNothing() {
    val l = log()
    assertEquals(0, l.remove(listOf()))
    assertFalse(Files.exists(path))
  }

  @Test
  fun replacingKeepsThePlaceTimeFileAndModel() {
    val l = log()
    val yes = FeedbackLabel.ACCEPTED
    val a = l.record(yes, "a.py", "qwen", "b1", "s1", "a1")
    val b = l.record(yes, "b.py", "q2", "b2", "s2", "a2")
    val fresh = l.replace(a, FeedbackLabel.UNDONE, "B", "S", "A")
    assertEquals(listOf(fresh, b), l.entries())
    val again = log().entries()
    assertEquals(listOf("S", "s2"), again.map { it.suggestion })
    val first = again[0]
    assertEquals("T1", first.time)
    assertSame(FeedbackLabel.UNDONE, first.label)
    assertEquals("a.py", first.file)
    assertEquals("qwen", first.model)
    assertEquals("B", first.before)
    assertEquals("A", first.after)
    val e = assertFailsWith<Comp1337Exception> {
      l.replace(a, FeedbackLabel.ACCEPTED, "x", "y", "z")
    }
    assertEquals("That entry is no longer in the history", e.reason)
    assertEquals(listOf("S", "s2"), l.entries().map { it.suggestion })
    l.replace(b, FeedbackLabel.ACCEPTED, "b2", "new", "a2")
    assertEquals(listOf("S", "new"), log().entries().map { it.suggestion })
  }

  @Test
  fun exportWritesTheWholeHistoryInItsOwnFormat() {
    val l = log()
    kept(l, "x")
    l.record(FeedbackLabel.UNDONE, "g.py", "m", "b", "y", "a")
    val out = dir.resolve("out.jsonl")
    assertEquals(2, l.exportTo(out))
    assertEquals(Files.readString(path), Files.readString(out))
    val empty = FeedbackLog(dir.resolve("none/h.jsonl"), legacy) { "t" }
    assertEquals(0, empty.exportTo(out))
    assertEquals("", Files.readString(out))
    val missing = dir.resolve("missing/out.jsonl")
    val e = assertFailsWith<Comp1337Exception> { l.exportTo(missing) }
    assertTrue(e.reason.startsWith("Cannot write $missing: "), e.reason)
  }

  private val otherPath: Path get() = dir.resolve("other/history.jsonl")

  private fun other() =
    FeedbackLog(otherPath, dir.resolve("other/old.jsonl")) { "N" }

  @Test
  fun importAddsNewEntriesAfterTheOldOnesAndOnlyOnce() {
    val source = log()
    kept(source, "x")
    source.record(FeedbackLabel.UNDONE, "g.py", "m", "b", "y", "a")
    val file = dir.resolve("in.jsonl")
    source.exportTo(file)
    val lines = Files.readAllLines(file)
    Files.writeString(
      file,
      lines[0] + "\n\n  \n" + lines[1] + "\n" + lines[0] + "\n",
    )
    val target = other()
    kept(target, "mine")
    assertEquals(2, target.importFrom(file))
    assertEquals(
      listOf("mine", "x", "y"),
      target.entries().map { it.suggestion },
    )
    assertSame(FeedbackLabel.UNDONE, target.entries()[2].label)
    assertEquals("T1", target.entries()[1].time)
    assertEquals(0, target.importFrom(file))
    assertEquals(
      listOf("mine", "x", "y"),
      other().entries().map { it.suggestion },
    )
  }

  @Test
  fun importingNothingNewWritesNothing() {
    val file = dir.resolve("in.jsonl")
    Files.writeString(file, "\n")
    assertEquals(0, other().importFrom(file))
    assertFalse(Files.exists(otherPath))
  }

  @Test
  fun aBadLineStopsTheWholeImport() {
    val source = log()
    kept(source, "x")
    val file = dir.resolve("in.jsonl")
    Files.writeString(file, Files.readString(path) + "\n{\"time\":3}\n")
    val target = other()
    val e = assertFailsWith<Comp1337Exception> { target.importFrom(file) }
    assertEquals(
      "Line 3 of $file is not a history entry; nothing was imported",
      e.reason,
    )
    assertNull(e.fix)
    assertTrue(target.entries().isEmpty())
    assertFalse(Files.exists(otherPath))
  }

  @Test
  fun anImportThatCannotBeReadOrSavedIsReported() {
    val gone = dir.resolve("gone.jsonl")
    val read = assertFailsWith<Comp1337Exception> {
      other().importFrom(gone)
    }
    assertTrue(read.reason.startsWith("Cannot read $gone: "), read.reason)
    val source = log()
    kept(source, "x")
    val blocked = dir.resolve("file")
    Files.writeString(blocked, "")
    val stuck = FeedbackLog(blocked.resolve("h.jsonl"), legacy) { "t" }
    val write = assertFailsWith<Comp1337Exception> {
      stuck.importFrom(path)
    }
    assertTrue(
      write.reason.startsWith(
        "Cannot write history ${blocked.resolve("h.jsonl")}: "
      ),
      write.reason,
    )
    assertTrue(stuck.entries().isEmpty())
  }

  @Test
  fun examplesRoundTripThroughTheFile() {
    val l = log()
    val e = l.record(
      FeedbackLabel.ACCEPTED, "a.py", "qwen", "before", "sugg", "after",
    )
    assertEquals("T1", e.time)
    l.record(FeedbackLabel.UNDONE, "", "", "b", "s", "a")
    val lines = Files.readAllLines(path)
    assertEquals(2, lines.size)
    val json = JsonParser.parseString(lines[0]).asJsonObject
    assertEquals(
      setOf(
        "time", "label", "file", "model", "before", "suggestion", "after",
      ),
      json.keySet(),
    )
    assertEquals("accepted", json.get("label").asString)
    val again = log().entries()
    assertEquals(2, again.size)
    val first = again[0]
    assertEquals("T1", first.time)
    assertSame(FeedbackLabel.ACCEPTED, first.label)
    assertEquals("a.py", first.file)
    assertEquals("qwen", first.model)
    assertEquals("before", first.before)
    assertEquals("sugg", first.suggestion)
    assertEquals("after", first.after)
    assertSame(FeedbackLabel.UNDONE, again[1].label)
    val fresh = log()
    assertEquals(listOf("sugg"), fresh.accepted().map { it.suggestion })
    assertEquals(1, fresh.count(FeedbackLabel.ACCEPTED))
    assertEquals(1, fresh.count(FeedbackLabel.UNDONE))
    assertEquals(l.entries().map { it.time }, again.map { it.time })
  }

  @Test
  fun theFileIsReadOnceAndBlankLinesAreSkipped() {
    val l = log()
    l.record(FeedbackLabel.ACCEPTED, "f", "m", "b", "s", "a")
    Files.writeString(path, Files.readString(path) + "\n   \n")
    assertEquals(1, log().entries().size)
    val line = Files.readAllLines(path)[0]
    Files.writeString(path, Files.readString(path) + line + "\n")
    assertEquals(1, l.entries().size)
    assertEquals(2, log().entries().size)
  }

  @Test
  fun forgettingDeletesEverything() {
    val l = log()
    l.record(FeedbackLabel.ACCEPTED, "f", "m", "b", "s", "a")
    l.forget()
    assertFalse(Files.exists(path))
    assertTrue(l.entries().isEmpty())
    assertEquals(0, l.count(FeedbackLabel.ACCEPTED))
    l.forget()
  }

  @Test
  fun anythingButAnExampleIsRefused() {
    val good = """{"time":"t","label":"undone","file":"f","model":"m",""" +
      """"before":"b","suggestion":"s","after":"a"}"""
    val bad = listOf(
      "{",
      "[]",
      "\"text\"",
      good.replace("\"undone\"", "\"maybe\""),
      good.replace(",\"after\":\"a\"", ""),
      good.replace("\"after\":\"a\"", "\"after\":3"),
      good.replace("\"after\":\"a\"", "\"after\":null"),
      good.replace("\"after\":\"a\"", "\"after\":{}"),
    )
    Files.createDirectories(path.parent)
    for (line in bad) {
      Files.writeString(path, "\n$line\n")
      val e = assertFailsWith<Comp1337Exception>(line) { log().entries() }
      assertEquals(
        "Line 2 of $path is not a history entry; delete the " +
          "history to start over",
        e.reason,
      )
      assertSame(Fix.DELETE_FEEDBACK, e.fix)
    }
    Files.writeString(path, good + "\n")
    assertEquals("s", log().entries().single().suggestion)
  }

  @Test
  fun unreadableAndUnwritableFilesAreReported() {
    Files.createDirectories(path.parent)
    Files.write(path, byteArrayOf(0xC3.toByte(), 0x28))
    val read = assertFailsWith<Comp1337Exception> { log().entries() }
    assertTrue(read.reason.startsWith("Cannot read history $path: "))
    assertSame(Fix.DELETE_FEEDBACK, read.fix)
    val blocked = dir.resolve("file")
    Files.writeString(blocked, "")
    val l = FeedbackLog(blocked.resolve("t.jsonl"), legacy) { "t" }
    val write = assertFailsWith<Comp1337Exception> {
      l.record(FeedbackLabel.ACCEPTED, "f", "m", "b", "s", "a")
    }
    assertTrue(write.reason.startsWith("Cannot write history "))
    assertTrue(l.entries().isEmpty())
  }

  private fun oldEntry(suggestion: String): String =
    """{"time":"t","label":"accepted","file":"f","model":"m",""" +
      """"before":"b","suggestion":"$suggestion","after":"a"}""" + "\n"

  @Test
  fun anOlderVersionsHistoryIsMovedOver() {
    Files.createDirectories(legacy.parent)
    Files.writeString(legacy, oldEntry("kept"))
    assertEquals("kept", log().accepted().single().suggestion)
    assertFalse(Files.exists(legacy))
    assertEquals(oldEntry("kept"), Files.readString(path))
  }

  @Test
  fun aCurrentHistoryWinsOverAnOldOne() {
    Files.createDirectories(path.parent)
    Files.writeString(path, oldEntry("new"))
    Files.writeString(legacy, oldEntry("old"))
    assertEquals("new", log().accepted().single().suggestion)
    assertEquals(oldEntry("old"), Files.readString(legacy))
  }

  @Test
  fun anOldFolderIsNotTakenForAHistory() {
    Files.createDirectories(legacy)
    assertTrue(log().entries().isEmpty())
    assertTrue(Files.isDirectory(legacy))
  }

  @Test
  fun aFailedMoveIsReported() {
    val stray = dir.resolve("old.jsonl")
    Files.writeString(stray, oldEntry("x"))
    val target = dir.resolve("missing/history.jsonl")
    val l = FeedbackLog(target, stray) { "t" }
    val e = assertFailsWith<Comp1337Exception> { l.entries() }
    assertTrue(
      e.reason.startsWith("Cannot move history $stray to $target: "),
      e.reason,
    )
    assertTrue(Files.exists(stray))
  }

  @Test
  fun forgettingAlsoDeletesAnOldHistory() {
    Files.createDirectories(legacy.parent)
    Files.writeString(legacy, oldEntry("old"))
    log().forget()
    assertFalse(Files.exists(legacy))
    assertFalse(Files.exists(path))
  }
}
