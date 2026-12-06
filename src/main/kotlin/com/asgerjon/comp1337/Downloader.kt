package com.asgerjon.comp1337

import java.net.http.HttpClient
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat

/**
 * Fetches an [Artifact] to disk, refusing it unless its SHA-256 matches
 * the pin. One connection to a CDN can be stuck at a fraction of the
 * line's speed (Hugging Face measured anywhere from 1 to 50 MB/s per
 * connection), so the file is fetched as pieces of [pieceBytes] over up
 * to [connections] connections at once, and a piece whose connection
 * stalls for [stallMs], by [clock], is fetched again; see
 * [PieceDownload]. Bytes go
 * into a `.partial` sibling that only becomes the destination by an
 * atomic rename after verification, so a crash or cancellation never
 * leaves a half-written file in place.
 */
class Downloader(
  private val http: HttpClient,
  private val connections: Int,
  private val pieceBytes: Long,
  private val stallMs: Long,
  private val clock: Ticker,
) {
  /**
   * Downloads [artifact] to [dest]. [progress] receives the byte count so
   * far a few times a second, on the calling thread; throwing from it
   * (for example a cancelled progress indicator) aborts the download and
   * removes the partial file.
   */
  fun download(artifact: Artifact, dest: Path, progress: ByteProgress) {
    Files.createDirectories(dest.parent)
    val partial = dest.resolveSibling(dest.fileName.toString() + ".partial")
    try {
      PieceDownload(
        http,
        artifact,
        partial,
        connections,
        pieceBytes,
        stallMs,
        clock,
      ).run(progress)
      verify(artifact, partial)
      Files.move(
        partial,
        dest,
        StandardCopyOption.REPLACE_EXISTING,
        StandardCopyOption.ATOMIC_MOVE,
      )
    } finally {
      Files.deleteIfExists(partial)
    }
  }

  private fun verify(artifact: Artifact, file: Path) {
    val digest = MessageDigest.getInstance("SHA-256")
    Files.newInputStream(file).use { input ->
      val buffer = ByteArray(HASH_BUFFER)
      var n = input.read(buffer)
      while (n != -1) {
        digest.update(buffer, 0, n)
        n = input.read(buffer)
      }
    }
    val actual = HexFormat.of().formatHex(digest.digest())
    if (actual != artifact.sha256) {
      throw Comp1337Exception(
        "Checksum mismatch for ${artifact.fileName}: expected " +
          "${artifact.sha256}, got $actual"
      )
    }
  }

  private companion object {
    const val HASH_BUFFER = 1 shl 20
  }
}
