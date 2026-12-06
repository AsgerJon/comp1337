package com.asgerjon.comp1337

import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * One download of [artifact] into [to], as pieces of [pieceBytes] fetched
 * by range requests over up to [connections] connections at once. Each
 * worker takes the next piece when it finishes one, so a slow connection
 * only holds up its own piece. A piece is tried up to [ATTEMPTS] times:
 * a broken or short connection, a request that fails, a server error
 * (5xx), no response headers for [stallMs], or no bytes for [stallMs]
 * while reading all count as a failed try. Any other status than 206
 * Partial Content fails the download at once, since asking again will
 * not change it. Both waits are measured by [clock]. Only the lookup
 * before the pieces leaves its wait to the HTTP client.
 *
 * The calling thread reports progress, abandons stalled connections, and
 * on any failure or cancellation interrupts the workers and waits for
 * them before it returns, so no thread outlives the download. The
 * interrupt ends a worker's wait wherever it is: for response headers
 * or for the next bytes. An interrupted worker sends nothing more.
 *
 * Where [Artifact.url] redirects (Hugging Face to its CDN, GitHub to its
 * storage), the redirect is followed once, before the pieces, and every
 * piece goes to where it led: one request to the site per download, not
 * one per piece. Such addresses are signed and expire, so a 403 from
 * one counts as a failed try and looks the address up again, once for
 * all workers that hit the same expired address.
 */
class PieceDownload(
  private val http: HttpClient,
  private val artifact: Artifact,
  private val to: Path,
  private val connections: Int,
  private val pieceBytes: Long,
  private val stallMs: Long,
  private val clock: Ticker,
) {
  private val original = URI.create(artifact.url)
  private val name = artifact.fileName
  private val pieces =
    ((artifact.size + pieceBytes - 1) / pieceBytes).toInt()
  private val next = AtomicInteger()
  private val done = AtomicLong()
  private val open = ConcurrentHashMap<Int, OpenRange>()

  private val failure = AtomicReference<Throwable?>()

  /** Where the pieces are fetched from; see the class comment. */
  private val target = AtomicReference<URI>()

  /**
   * Fetches every piece. [progress] gets the byte count so far a few
   * times a second and once at the end, on this thread; whatever it
   * throws ends the download and is rethrown.
   */
  fun run(progress: ByteProgress) {
    // Start empty; every piece writes its own part of the file.
    Files.write(to, ByteArray(0))
    target.set(lookUp())
    val workers = ArrayList<Thread>()
    for (id in 0 until minOf(connections, pieces)) {
      val worker = Thread(Runnable { work(id) }, "comp1337 download $id")
      worker.start()
      workers.add(worker)
    }
    try {
      while (failure.get() == null && anyAlive(workers)) {
        progress.bytes(done.get())
        abandonStalled()
        Thread.sleep(POLL_MS)
      }
    } finally {
      stop(workers)
      for (worker in workers) worker.join()
    }
    failure.get()?.let { throw it }
    progress.bytes(done.get())
  }

  /**
   * Asks [Artifact.url] for its first byte, following any redirect, and
   * returns where the answer came from.
   */
  private fun lookUp(): URI {
    val request = HttpRequest.newBuilder(original)
      .header("Range", "bytes=0-0")
      .timeout(Duration.ofMillis(stallMs))
      .build()
    val response = try {
      http.send(request, HttpResponse.BodyHandlers.discarding())
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot reach ${artifact.url}: $e", e)
    }
    val status = response.statusCode()
    if (status != 206) {
      throw Comp1337Exception("Download of $name failed: HTTP $status")
    }
    return response.uri()
  }

  /**
   * Looks the address up again after [expired] was refused, unless
   * another worker already replaced it.
   */
  @Synchronized
  private fun refresh(expired: URI) {
    if (target.get() == expired) target.set(lookUp())
  }

  private fun anyAlive(workers: List<Thread>): Boolean {
    for (worker in workers) {
      if (worker.isAlive) return true
    }
    return false
  }

  private fun work(id: Int) {
    while (failure.get() == null) {
      val index = next.getAndIncrement()
      if (index >= pieces) return
      try {
        piece(id, index)
      } catch (e: Throwable) {
        // The first failure is the one reported.
        failure.compareAndSet(null, e)
      }
    }
  }

  private fun piece(id: Int, index: Int) {
    val start = index * pieceBytes
    val end = minOf(artifact.size, start + pieceBytes)
    var attempt = 1
    while (true) {
      val broke = fetch(id, start, end) ?: return
      if (attempt == ATTEMPTS) {
        throw Comp1337Exception("Download of $name broke off: $broke", broke)
      }
      attempt += 1
    }
  }

  /**
   * Fetches bytes [start] up to [end] (exclusive) into the same place in
   * the file. Returns null when the piece is complete, or the failure of a
   * try worth repeating, having taken its bytes back out of the count.
   */
  private fun fetch(id: Int, start: Long, end: Long): IOException? {
    var written = 0L
    val uri = target.get()
    val request = HttpRequest.newBuilder(uri)
      .header("Range", "bytes=$start-${end - 1}")
      .build()
    try {
      val response = answer(id, request)
      response.body().use { input ->
        val status = response.statusCode()
        if (status / 100 == 5) throw IOException("HTTP $status")
        if (status == 403 && uri != original) {
          refresh(uri)
          throw IOException("HTTP 403; the signed address expired")
        }
        if (status != 206) {
          throw Comp1337Exception("Download of $name failed: HTTP $status")
        }
        val range = OpenRange(input, clock, clock.nowMs())
        open[id] = range
        val wanted = end - start
        RandomAccessFile(to.toFile(), "rw").use { file ->
          file.seek(start)
          val buffer = ByteArray(READ_BUFFER)
          var n = input.read(buffer)
          while (n != -1) {
            if (written + n > wanted) {
              throw IOException("more than the $wanted bytes asked for")
            }
            file.write(buffer, 0, n)
            written += n
            // Touched before counted: bytes that show in the count
            // have always been taken off the stall clock already.
            range.touch()
            done.addAndGet(n.toLong())
            n = input.read(buffer)
          }
        }
        if (written != wanted) {
          throw IOException("only $written of $wanted bytes")
        }
      }
      return null
    } catch (e: IOException) {
      done.addAndGet(-written)
      return e
    }
  }

  /**
   * Sends [request] and waits for the response headers. The wait is an
   * open range like the reading of a body: it counts from before the
   * request is sent, and [abandonStalled] cancels it after [stallMs],
   * which fails this try, as a request that fails does. A worker that
   * was interrupted sends nothing; one interrupted while it waits
   * cancels its request.
   */
  private fun answer(
    id: Int,
    request: HttpRequest,
  ): HttpResponse<InputStream> {
    if (Thread.currentThread().isInterrupted) throw InterruptedException()
    val since = clock.nowMs()
    val pending =
      http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
    val wait = OpenRange({ pending.cancel(true) }, clock, since)
    open[id] = wait
    try {
      return pending.get()
    } catch (e: InterruptedException) {
      pending.cancel(true)
      throw e
    } catch (e: Exception) {
      if (wait.abandoned) {
        throw IOException("no response headers for $stallMs ms")
      }
      throw IOException("request failed: ${e.message}", e)
    }
  }

  /**
   * Abandons every connection that has delivered nothing for [stallMs].
   * A worker's finished range stays in [open] until its next one takes
   * its place; abandoning a finished range does nothing.
   */
  private fun abandonStalled() {
    val now = clock.nowMs()
    for (range in open.values) {
      if (range.stalledAt(now, stallMs)) range.close()
    }
  }

  /**
   * Ends the download for every worker. The interrupt breaks off
   * whatever a worker is waiting for, and an interrupted worker cannot
   * start another request: [answer] refuses before it sends, which
   * [work] takes as the end.
   */
  private fun stop(workers: List<Thread>) {
    for (worker in workers) worker.interrupt()
  }

  companion object {
    /** How many times a piece is fetched before the download fails. */
    const val ATTEMPTS: Int = 4

    /** How often the calling thread reports and looks for stalls. */
    const val POLL_MS: Long = 100

    private const val READ_BUFFER = 64 * 1024
  }
}
