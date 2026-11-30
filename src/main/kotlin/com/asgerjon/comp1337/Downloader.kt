package com.asgerjon.comp1337

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat

/**
 * Fetches an [Artifact] to disk, refusing it unless its size and SHA-256
 * match the pin. Bytes stream into a `.partial` sibling that only becomes
 * the destination by an atomic rename after verification, so a crash or
 * cancellation never leaves a half-written file in place.
 */
class Downloader(private val http: HttpClient) {
  /**
   * Downloads [artifact] to [dest]. [progress] receives the byte count so
   * far after every chunk; throwing from it (for example a cancelled
   * progress indicator) aborts the download and removes the partial file.
   */
  fun download(artifact: Artifact, dest: Path, progress: ByteProgress) {
    Files.createDirectories(dest.parent)
    val partial = dest.resolveSibling(dest.fileName.toString() + ".partial")
    try {
      fetch(artifact, partial, progress)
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

  private fun fetch(artifact: Artifact, to: Path, progress: ByteProgress) {
    val name = artifact.fileName
    val request = HttpRequest.newBuilder(URI.create(artifact.url)).build()
    val response = try {
      http.send(request, HttpResponse.BodyHandlers.ofInputStream())
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot download $name: $e", e)
    }
    val digest = MessageDigest.getInstance("SHA-256")
    var total = 0L
    try {
      response.body().use { input ->
        val status = response.statusCode()
        if (status != 200) {
          throw Comp1337Exception("Download of $name failed: HTTP $status")
        }
        Files.newOutputStream(to).use { out ->
          val buffer = ByteArray(CHUNK)
          var n = input.read(buffer)
          while (n != -1) {
            total += n
            if (total > artifact.size) {
              throw Comp1337Exception(
                "Download of $name is larger than the pinned " +
                  "${artifact.size} bytes"
              )
            }
            out.write(buffer, 0, n)
            digest.update(buffer, 0, n)
            progress.bytes(total)
            n = input.read(buffer)
          }
        }
      }
    } catch (e: IOException) {
      throw Comp1337Exception("Download of $name broke off: $e", e)
    }
    if (total != artifact.size) {
      throw Comp1337Exception(
        "Download of $name is $total bytes; the pin says ${artifact.size}"
      )
    }
    val actual = HexFormat.of().formatHex(digest.digest())
    if (actual != artifact.sha256) {
      throw Comp1337Exception(
        "Checksum mismatch for $name: expected ${artifact.sha256}, " +
          "got $actual"
      )
    }
  }

  private companion object {
    const val CHUNK = 64 * 1024
  }
}
