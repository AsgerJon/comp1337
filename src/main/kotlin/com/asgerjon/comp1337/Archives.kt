package com.asgerjon.comp1337

import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.GZIPInputStream
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively

/**
 * Unpacks a release archive into a directory all at once: extraction
 * goes to a `.partial` sibling that replaces the destination by an
 * atomic rename only when every entry was written.
 */
object Archives {
  /** Unpacks [archive] of [kind] so that [dest] holds its entries. */
  fun unpack(archive: Path, kind: ArchiveKind, dest: Path) {
    val partial = dest.resolveSibling(dest.fileName.toString() + ".partial")
    deleteTree(partial)
    Files.createDirectories(partial)
    try {
      // Release archives are tens of MB; reading them whole keeps the
      // extractors free of stream lifetimes.
      val raw = ByteArrayInputStream(Files.readAllBytes(archive))
      when (kind) {
        ArchiveKind.TAR_GZ ->
          TarExtractor.extract(GZIPInputStream(raw), partial)
        ArchiveKind.ZIP -> ZipExtractor.extract(raw, partial)
      }
      deleteTree(dest)
      Files.move(partial, dest, StandardCopyOption.ATOMIC_MOVE)
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot unpack ${archive.fileName}: $e", e)
    } finally {
      deleteTree(partial)
    }
  }

  /**
   * Deletes [path] and everything below it, never following links. A
   * missing path is fine.
   */
  @OptIn(ExperimentalPathApi::class)
  fun deleteTree(path: Path) {
    path.deleteRecursively()
  }
}
