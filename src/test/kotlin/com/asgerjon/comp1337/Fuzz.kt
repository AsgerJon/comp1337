package com.asgerjon.comp1337

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import java.util.Random

/**
 * A source of stupid input for [FuzzTest]. The same [seed] always gives
 * the same inputs, so a failure can be run again.
 */
class Fuzz(seed: Long) {
  private val random = Random(seed)

  fun int(bound: Int): Int = random.nextInt(bound)

  fun chance(percent: Int): Boolean = random.nextInt(100) < percent

  fun <T> pick(items: List<T>): T = items[random.nextInt(items.size)]

  /** An Int that likes the edges: 0, -1, the extremes, or anything. */
  fun number(): Int = when (random.nextInt(8)) {
    0 -> 0
    1 -> -1
    2 -> Int.MAX_VALUE
    3 -> Int.MIN_VALUE
    4 -> random.nextInt(100_000)
    5 -> random.nextInt(2_000)
    else -> random.nextInt()
  }

  /** A size in bytes, from nothing to more than any disk. */
  fun size(): Long = when (random.nextInt(4)) {
    0 -> random.nextInt(2_000).toLong()
    1 -> random.nextInt(Int.MAX_VALUE).toLong()
    2 -> Long.MAX_VALUE / 16
    else -> random.nextLong() ushr (1 + random.nextInt(40))
  }

  /**
   * Up to [max] characters of anything a keyboard, a paste or a broken
   * file can hold: control characters, every kind of line end, emoji,
   * halves of emoji, JSON and FIM syntax, and plain text.
   */
  fun text(max: Int): String {
    val length = random.nextInt(max + 1)
    val out = StringBuilder()
    while (out.length < length) out.append(piece())
    return out.toString()
  }

  private fun piece(): String = when (random.nextInt(14)) {
    0 -> pick(SPACES)
    1 -> pick(SYNTAX)
    2 -> random.nextInt(32).toChar().toString()
    3 -> String(Character.toChars(0x1F600 + random.nextInt(80)))
    4 -> (0xD800 + random.nextInt(0x800)).toChar().toString()
    5 -> (0x80 + random.nextInt(0x780)).toChar().toString()
    6 -> random.nextInt(0x10000).toChar().toString()
    7 -> pick(WORDS)
    8 -> pick(LINES)
    else -> (' ' + random.nextInt(95)).toString()
  }

  /** Lines that look like code, with indentation and blank lines. */
  fun code(maxLines: Int): String {
    val out = StringBuilder()
    for (line in 0 until random.nextInt(maxLines + 1)) {
      out.append(" ".repeat(2 * random.nextInt(4)))
      out.append(if (chance(15)) text(20) else pick(LINES))
      out.append(if (chance(10)) "\r\n" else "\n")
    }
    return out.toString()
  }

  /** Any JSON value, nested up to [depth] deep, as a tree. */
  fun json(depth: Int): JsonElement {
    val leaf = depth <= 0 || chance(40)
    if (leaf) {
      return when (random.nextInt(5)) {
        0 -> JsonNull.INSTANCE
        1 -> JsonPrimitive(random.nextBoolean())
        2 -> JsonPrimitive(number())
        else -> JsonPrimitive(text(12))
      }
    }
    if (chance(50)) {
      val array = JsonArray()
      for (item in 0 until random.nextInt(4)) array.add(json(depth - 1))
      return array
    }
    val o = JsonObject()
    for (item in 0 until random.nextInt(4)) {
      val key = if (chance(60)) pick(KEYS) else text(6)
      o.add(key, json(depth - 1))
    }
    return o
  }

  /** [valid] with a few characters cut, added, swapped or repeated. */
  fun mangled(valid: String): String {
    var s = valid
    for (round in 0..random.nextInt(3)) {
      val at = random.nextInt(s.length + 1)
      val to = minOf(s.length, at + random.nextInt(8))
      s = when (random.nextInt(5)) {
        0 -> s.substring(0, at) + s.substring(to)
        1 -> s.substring(0, at) + text(6) + s.substring(at)
        2 -> s.substring(0, at) + s.substring(at, to) + s.substring(at)
        3 -> s.substring(0, at)
        else -> s.substring(0, at) + pick(SYNTAX) + s.substring(to)
      }
    }
    return s
  }

  /** Something typed where an address belongs. */
  fun endpoint(): String = when (random.nextInt(8)) {
    0 -> text(30)
    1 -> pick(SCHEMES) + pick(HOSTS) + pick(TAILS)
    2 -> pick(SCHEMES) + text(12) + pick(TAILS)
    3 -> pick(SCHEMES) + "[" + pick(V6) + "]" + pick(TAILS)
    4 -> pick(SCHEMES) + "[" + pick(V6) + "%" + text(5) + "]" + pick(TAILS)
    5 -> mangled("http://127.0.0.1:1234/v1")
    6 -> pick(SCHEMES) + octets() + pick(TAILS)
    else -> " " + pick(SCHEMES) + pick(HOSTS) + pick(TAILS) + " "
  }

  private fun octets(): String {
    val parts = ArrayList<String>()
    for (part in 0 until 1 + random.nextInt(5)) {
      parts.add(pick(OCTETS))
    }
    return parts.joinToString(".")
  }

  /** [text] with everything outside printable ASCII spelled out. */
  fun show(text: String): String {
    val out = StringBuilder()
    for (c in text) {
      if (c in ' '..'~') {
        out.append(c)
      } else {
        out.append("\\u%04x".format(c.code))
      }
    }
    return out.toString()
  }

  companion object {
    /**
     * How many inputs each test tries. COMP1337_FUZZ raises it for a
     * long hunt; the default keeps the normal test run quick.
     */
    val CASES: Int = System.getenv("COMP1337_FUZZ")?.toInt() ?: 2_000

    private val SPACES =
      listOf(" ", "\t", "\n", "\r", "\r\n", "\u000B", " ", " ", "")
    private val SYNTAX = listOf(
      "{", "}", "[", "]", "\"", "'", ":", ",", "\\", "\\u", "\\ud83d",
      "<|fim_prefix|>", "<|fim_suffix|>", "<|fim_middle|>", "<|file_sep|>",
      "<|endoftext|>", "%", "%25", "/", "//", "?", "#", "@", "<", ">", "&",
    )
    private val WORDS = listOf(
      "null", "true", "false", "NaN", "-0", "1e999", "accepted", "undone",
      "localhost", "127.0.0.1", "choices", "content", "text",
    )
    private val LINES = listOf(
      "def mean(values):", "return total / len(values)", "import os",
      "class A(B):", "if x == 1:", "pass", "x = [1, 2, 3]", "# comment",
      "print(\"hi\")", "",
    )
    private val KEYS = listOf(
      "choices", "text", "finish_reason", "content", "stop_type", "time",
      "label", "file", "model", "before", "suggestion", "after",
    )
    private val SCHEMES = listOf(
      "http://", "https://", "HTTP://", "ftp://", "file:///", "http:/",
      "http:", "", "//", "javascript:",
    )
    private val HOSTS = listOf(
      "localhost", "LOCALHOST", "127.0.0.1", "127.1", "127.0.0.1.", "0",
      "127.0.0.256", "0x7f.0.0.1", "2130706433", "localhost.evil.com",
      "127.0.0.1.evil.com", "evil.com", "user@127.0.0.1", "127.0.0.1@evil",
      "[::1]", "[::ffff:127.0.0.1]", "[::]", "[fe80::1]", "1.2.3.4",
      "127.0.0.01", "127.000.0.1", "0177.0.0.1", "①②⑦.0.0.1", "",
    )
    private val V6 = listOf(
      "::1", "::", "fe80::1", "::ffff:127.0.0.1", "0:0:0:0:0:0:0:1",
      "2001:db8::1", "::ffff:1.2.3.4", "1::2::3", "g::1", "",
    )
    private val TAILS = listOf(
      "", "/", "/v1", ":1234", ":1234/v1", ":99999", ":-1", ":x", "?a",
    )
    private val OCTETS =
      listOf("127", "0", "1", "255", "256", "0127", "1e2", "", "a", "-1")
  }
}
