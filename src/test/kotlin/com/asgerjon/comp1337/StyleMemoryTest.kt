package com.asgerjon.comp1337

import com.google.gson.JsonParser
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StyleMemoryTest {
  @TempDir
  lateinit var dir: Path

  private var tick = 0
  private val path: Path get() = dir.resolve("sub/style.jsonl")

  private fun memory() = StyleMemory(path) {
    tick += 1
    "T$tick"
  }

  private fun StyleMemory.keep(before: String, kept: String) =
    record(StyleOutcome.KEPT, "f.py", "m", before, kept, kept, "")

  @Test
  fun recordsRoundTripThroughTheFile() {
    val m = memory()
    val e = m.record(
      StyleOutcome.KEPT, "a.py", "qwen", "before", "offered", "kept",
      "after",
    )
    assertEquals("T1", e.time)
    assertEquals("before", e.before)
    assertEquals("after", e.after)
    m.record(StyleOutcome.ERASED, "", "", "b", "o", "", "a")
    val lines = Files.readAllLines(path)
    assertEquals(2, lines.size)
    val json = JsonParser.parseString(lines[0]).asJsonObject
    assertEquals(
      setOf(
        "time", "outcome", "file", "model", "before", "offered", "kept",
        "after",
      ),
      json.keySet(),
    )
    assertEquals("kept", json.get("outcome").asString)
    val again = memory().entries()
    assertEquals(2, again.size)
    val first = again[0]
    assertEquals("T1", first.time)
    assertSame(StyleOutcome.KEPT, first.outcome)
    assertEquals("a.py", first.file)
    assertEquals("qwen", first.model)
    assertEquals(e.before, first.before)
    assertEquals("offered", first.offered)
    assertEquals("kept", first.kept)
    assertEquals(e.after, first.after)
    assertSame(StyleOutcome.ERASED, again[1].outcome)
    assertEquals(1, memory().countKept())
    assertEquals(m.entries().map { it.time }, again.map { it.time })
  }

  @Test
  fun theFileIsReadOnceAndBlankLinesAreSkipped() {
    Files.createDirectories(path.parent)
    val m = memory()
    m.keep("a", "b")
    Files.writeString(path, Files.readString(path) + "\n   \n")
    assertEquals(1, memory().entries().size)
    val line = Files.readAllLines(path)[0]
    Files.writeString(path, Files.readString(path) + line + "\n")
    assertEquals(1, m.entries().size)
    assertEquals(2, memory().entries().size)
  }

  @Test
  fun forgettingDeletesEverything() {
    val m = memory()
    m.keep("a", "b")
    m.forget()
    assertFalse(Files.exists(path))
    assertTrue(m.entries().isEmpty())
    assertEquals(0, m.countKept())
    m.forget()
  }

  private fun corrupt(line: String): Comp1337Exception {
    Files.createDirectories(path.parent)
    Files.writeString(path, "\n$line\n")
    return assertFailsWith<Comp1337Exception>(line) { memory().entries() }
  }

  @Test
  fun anythingButAnEntryIsRefused() {
    val good = """{"time":"t","outcome":"kept","file":"f","model":"m",""" +
      """"before":"b","offered":"o","kept":"k","after":"a"}"""
    val bad = listOf(
      "{",
      "[]",
      "\"text\"",
      good.replace("\"kept\",", "\"maybe\","),
      good.replace(",\"after\":\"a\"", ""),
      good.replace("\"after\":\"a\"", "\"after\":3"),
      good.replace("\"after\":\"a\"", "\"after\":null"),
      good.replace("\"after\":\"a\"", "\"after\":{}"),
    )
    for (line in bad) {
      val e = corrupt(line)
      assertEquals(
        "Line 2 of $path is not a style memory entry; forget the " +
          "learned style to start over",
        e.reason,
      )
      assertSame(Fix.FORGET_STYLE, e.fix)
    }
    Files.writeString(path, good + "\n")
    assertEquals("k", memory().entries().single().kept)
  }

  @Test
  fun unreadableAndUnwritableFilesAreReported() {
    Files.createDirectories(path.parent)
    Files.write(path, byteArrayOf(0xC3.toByte(), 0x28))
    val read = assertFailsWith<Comp1337Exception> { memory().entries() }
    assertTrue(read.reason.startsWith("Cannot read style memory $path: "))
    assertSame(Fix.FORGET_STYLE, read.fix)
    val blocked = dir.resolve("file")
    Files.writeString(blocked, "")
    val m = StyleMemory(blocked.resolve("style.jsonl")) { "t" }
    val write = assertFailsWith<Comp1337Exception> { m.keep("a", "b") }
    assertTrue(write.reason.startsWith("Cannot write style memory "))
    assertTrue(m.entries().isEmpty())
  }

  @Test
  fun findKeptRanksByWordsSharedThenNewest() {
    val m = memory()
    m.keep("alpha beta ", "gamma")
    m.keep("alpha ", "x")
    m.keep("alpha beta ", "gamma")
    m.keep("unrelated ", "words")
    m.record(
      StyleOutcome.ERASED, "", "", "alpha beta ", "gamma", "gamma", "",
    )
    m.keep("alpha beta ", "   ")
    val found = m.findKept("alpha beta gamma", 8, 10_000)
    assertEquals(listOf("T3", "T1", "T2"), found.map { it.time })
    assertEquals(listOf<StyleEntry>(), m.findKept("alpha", 0, 10_000))
    val e = assertFailsWith<IllegalArgumentException> {
      m.findKept("alpha", -1, 10_000)
    }
    assertEquals("count must not be negative, got -1", e.message)
    assertEquals(listOf("T3", "T1"), m.findKept("alpha beta gamma", 2, 9_999)
      .map { it.time })
  }

  @Test
  fun onlyTheEndOfAnEntrysCodeIsCompared() {
    val m = memory()
    m.keep("zeta" + " ".repeat(600), "x")
    assertEquals(listOf<StyleEntry>(), m.findKept("zeta", 8, 10_000))
  }

  @Test
  fun onlyTheEndOfTheCodeAtTheCaretIsCompared() {
    val m = memory()
    m.keep("zeta ", "x")
    val far = "zeta" + " ".repeat(600) + "q"
    assertEquals(listOf<StyleEntry>(), m.findKept(far, 8, 10_000))
    assertEquals(1, m.findKept("zeta", 8, 10_000).size)
  }

  @Test
  fun theBudgetCapsTheTotalAndLetsSmallerOnesIn() {
    val m = memory()
    m.keep("w " + "a".repeat(10) + " ", "k")
    m.keep("w " + "b".repeat(20) + " ", "k")
    m.keep("w ", "k")
    val sizes = m.entries().map { StyleMemory.show(it).length }
    assertEquals(listOf(14, 24, 3), sizes)
    val found = m.findKept("w", 8, 17)
    assertEquals(listOf("T3", "T1"), found.map { it.time })
    assertEquals(
      listOf("T3", "T2"),
      m.findKept("w", 8, 27).map { it.time },
    )
    assertEquals(listOf("T3"), m.findKept("w", 8, 16).map { it.time })
  }

  @Test
  fun examplesAreTheShownForm() {
    val m = memory()
    m.keep("def add", "(a, b)")
    m.keep("def add", "")
    assertEquals(listOf("def add(a, b)"), m.examples("def add", 3))
    assertEquals(listOf<String>(), m.examples("nothing shared", 3))
  }
}
