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
  private val path: Path get() = dir.resolve("sub/training.jsonl")

  private fun log() = FeedbackLog(path) {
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
        "Line 2 of $path is not a training example; delete the " +
          "training data to start over",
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
    assertTrue(read.reason.startsWith("Cannot read training data $path: "))
    assertSame(Fix.DELETE_FEEDBACK, read.fix)
    val blocked = dir.resolve("file")
    Files.writeString(blocked, "")
    val l = FeedbackLog(blocked.resolve("t.jsonl")) { "t" }
    val write = assertFailsWith<Comp1337Exception> {
      l.record(FeedbackLabel.ACCEPTED, "f", "m", "b", "s", "a")
    }
    assertTrue(write.reason.startsWith("Cannot write training data "))
    assertTrue(l.entries().isEmpty())
  }
}
