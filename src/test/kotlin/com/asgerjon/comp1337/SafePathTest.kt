package com.asgerjon.comp1337

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SafePathTest {
  @TempDir
  lateinit var dir: Path

  private fun root(): Path = dir.resolve("r")

  @Test
  fun entriesResolveInsideTheRoot() {
    assertEquals(root().resolve("a/b"), SafePath.entry(root(), "a/b"))
    assertEquals(root().resolve("b"), SafePath.entry(root(), "a/../b"))
  }

  @Test
  fun entriesWorkWithAnUnnormalizedRoot() {
    val messy = dir.resolve("r/./")
    assertEquals(root().resolve("x"), SafePath.entry(messy, "x"))
  }

  @Test
  fun escapingEntriesAreRefused() {
    val names = listOf("../x", "a/../../x", "/etc/passwd", "", ".", "a/..")
    for (name in names) {
      val e = assertFailsWith<Comp1337Exception>(name) {
        SafePath.entry(root(), name)
      }
      assertEquals("Archive entry '$name' escapes ${root()}", e.reason)
    }
  }

  @Test
  fun linkTargetsInsideTheRootAreKeptRelative() {
    val link = root().resolve("d/l")
    assertEquals(Path.of("x"), SafePath.linkTarget(root(), link, "x"))
    assertEquals(Path.of("../y"), SafePath.linkTarget(root(), link, "../y"))
    val messy = dir.resolve("r/./")
    assertEquals(Path.of("x"), SafePath.linkTarget(messy, link, "x"))
  }

  @Test
  fun escapingOrAbsoluteLinkTargetsAreRefused() {
    val link = root().resolve("d/l")
    val inside = root().resolve("x").toString()
    for (target in listOf("../../z", inside, "/etc/passwd")) {
      val e = assertFailsWith<Comp1337Exception>(target) {
        SafePath.linkTarget(root(), link, target)
      }
      assertEquals(
        "Archive symlink l -> '$target' escapes ${root()}",
        e.reason,
      )
    }
  }
}
