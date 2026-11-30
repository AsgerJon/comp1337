package com.asgerjon.comp1337

import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipInputStream

/** Extracts the Windows llama.cpp zips, refusing entries that escape. */
object ZipExtractor {
  /** Extracts the zip [input] into the directory [root]. */
  fun extract(input: InputStream, root: Path) {
    val zip = ZipInputStream(input)
    var entry = zip.nextEntry
    while (entry != null) {
      val target = SafePath.entry(root, entry.name)
      if (entry.isDirectory) {
        Files.createDirectories(target)
      } else {
        Files.createDirectories(target.parent)
        Files.copy(zip, target)
      }
      entry = zip.nextEntry
    }
  }
}
