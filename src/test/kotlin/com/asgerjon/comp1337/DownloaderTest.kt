package com.asgerjon.comp1337

import com.asgerjon.comp1337.FakeModelServer.Fault
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.net.http.HttpClient
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * No test here depends on how fast the machine is. What is to hang,
 * hangs until the test lets it go; what is to happen in some order is
 * made to; and the time that decides whether a piece has stalled only
 * moves when a test moves it. A test that waited for something that
 * never comes would not end, so the time limit turns that into a
 * failure.
 */
@Timeout(120)
class DownloaderTest {
  @TempDir
  lateinit var dir: Path

  private val server = FakeModelServer()
  private val http = HttpClient.newBuilder()
    .followRedirects(HttpClient.Redirect.NORMAL)
    .build()

  // 200,000 bytes in pieces of 50,000: starts 0, 50k, 100k and 150k.
  private val bytes = ByteArray(200_000) { (it % 251).toByte() }

  /**
   * The time by which a piece counts as stalled. It stands still
   * unless a test moves it, so no piece stalls because the machine is
   * slow. Workers read it too.
   */
  @Volatile
  private var now = 0L

  private fun downloader(stallMs: Long = STALL) =
    Downloader(http, 3, PIECE, stallMs) { now }

  @AfterTest
  fun stop() {
    server.close()
  }

  private fun artifact(
    path: String = "/a.bin",
    content: ByteArray = bytes,
    sha: String = sha256(content),
  ) = Artifact(server.url(path), "a.bin", content.size.toLong(), sha)

  private fun dest(): Path = dir.resolve("sub").resolve("a.bin")

  private fun partial(): Path = dir.resolve("sub").resolve("a.bin.partial")

  private fun ranges(): Set<String?> = server.requests
    .filter { it.path == "/a.bin" && it.range != FakeModelServer.LOOKUP }
    .map { it.range }
    .toSet()

  private fun lookups(path: String): Int = server.requests.count {
    it.path == path && it.range == FakeModelServer.LOOKUP
  }

  private fun workersAlive(): Boolean = Thread.getAllStackTraces().keys
    .any { it.isAlive && it.name.startsWith("comp1337 download") }

  private fun refused(
    a: Artifact = artifact(),
    d: Downloader = downloader(),
  ): Comp1337Exception {
    val e = assertFailsWith<Comp1337Exception> {
      d.download(a, dest()) {}
    }
    assertFalse(Files.exists(dest()))
    assertFalse(Files.exists(partial()))
    assertFalse(workersAlive())
    return e
  }

  @Test
  fun downloadsInPiecesAndReportsProgress() {
    server.serve("/a.bin", bytes)
    val seen = mutableListOf<Long>()
    downloader().download(artifact(), dest()) { seen += it }
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    assertFalse(Files.exists(partial()))
    assertEquals(
      setOf(
        "bytes=0-49999",
        "bytes=50000-99999",
        "bytes=100000-149999",
        "bytes=150000-199999",
      ),
      ranges(),
    )
    // One lookup, then the four pieces.
    assertEquals(1, lookups("/a.bin"))
    assertEquals(5, server.requests.size)
    assertEquals(200_000L, seen.last())
    assertEquals(seen.sorted(), seen)
    assertFalse(workersAlive())
    assertEquals(4, PieceDownload.ATTEMPTS)
    assertEquals(100L, PieceDownload.POLL_MS)
  }

  @Test
  fun aSmallFileIsOnePiece() {
    val small = bytes.copyOf(30_000)
    server.serve("/a.bin", small)
    downloader().download(artifact(content = small), dest()) {}
    assertContentEquals(small, Files.readAllBytes(dest()))
    assertEquals(setOf("bytes=0-29999"), ranges())
    assertEquals(1, server.mostAtOnce)
  }

  @Test
  fun piecesAreFetchedAtTheSameTime() {
    server.serve("/a.bin", bytes)
    for (start in listOf(0L, 50_000L, 100_000L)) {
      server.fault("/a.bin", start, Fault.STALL_HEADERS)
    }
    val seen = mutableListOf<Long>()
    val started = System.nanoTime()
    downloader().download(artifact(), dest()) {
      seen += it
      // The three pieces are answered only when the server holds all
      // three at the same time. Fetched one after another, they would
      // never be, and the download would not end.
      if (seen.size >= 3 && server.requests.size == 4) server.release()
    }
    val tookMs = (System.nanoTime() - started) / 1_000_000
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    // Three connections, never more.
    assertEquals(3, server.mostAtOnce)
    // A progress report every POLL_MS: far fewer than a busy loop
    // would make in the same time, however long that time was.
    val most = tookMs / (PieceDownload.POLL_MS / 2) + 5
    assertTrue(seen.size <= most, "${seen.size} reports in $tookMs ms")
  }

  @Test
  fun aRedirectIsFollowedOnceForAllPieces() {
    server.serve("/a.bin", bytes)
    server.redirects["/r"] = "/a.bin"
    downloader().download(artifact("/r"), dest()) {}
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    // One request to the site; the pieces go where it pointed.
    assertEquals(1, server.requests.count { it.path == "/r" })
    assertEquals(4, ranges().size)
  }

  @Test
  fun anExpiredAddressIsLookedUpAgainOnce() {
    server.serve("/a.bin", bytes)
    server.redirects["/r"] = "/a.bin"
    for (start in listOf(0L, 50_000L, 100_000L)) {
      server.fault("/a.bin", start, Fault.FORBIDDEN)
    }
    downloader().download(artifact("/r"), dest()) {}
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    // The first lookup, and one more for all three refused pieces.
    assertEquals(2, server.requests.count { it.path == "/r" })
    assertEquals(2, server.rangeRequests("/a.bin", 50_000))
  }

  @Test
  fun aRefusalFromTheAddressItselfFailsAtOnce() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 50_000, Fault.FORBIDDEN)
    assertEquals("Download of a.bin failed: HTTP 403", refused().reason)
    assertEquals(1, lookups("/a.bin"))
  }

  @Test
  fun aFailedLookupFailsBeforeAnyPiece() {
    server.serve("/a.bin", bytes)
    server.faultLookup("/a.bin", Fault.MISSING)
    assertEquals("Download of a.bin failed: HTTP 404", refused().reason)
    assertEquals(1, server.requests.size)
  }

  @Test
  fun aLookupWithoutAnswerIsReported() {
    server.serve("/a.bin", bytes)
    server.faultLookup("/a.bin", Fault.STALL_HEADERS)
    val e = refused(d = downloader(stallMs = 300))
    assertTrue(
      e.reason.startsWith(
        "Cannot reach ${server.url("/a.bin")}: " +
          "java.net.http.HttpTimeoutException"
      ),
      e.reason,
    )
    assertIs<IOException>(e.cause)
  }

  @Test
  fun replacesAnExistingFile() {
    server.serve("/a.bin", bytes)
    Files.createDirectories(dest().parent)
    Files.writeString(dest(), "old")
    downloader().download(artifact(), dest()) {}
    assertContentEquals(bytes, Files.readAllBytes(dest()))
  }

  @Test
  fun checksumMismatchIsRefused() {
    server.serve("/a.bin", bytes)
    val wrong = sha256(ByteArray(1))
    val e = refused(artifact(sha = wrong))
    assertEquals(
      "Checksum mismatch for a.bin: expected $wrong, got ${sha256(bytes)}",
      e.reason,
    )
  }

  @Test
  fun aBrokenPieceIsFetchedAgainAndCountedOnce() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 50_000, Fault.CUT, Fault.CUT)
    val seen = mutableListOf<Long>()
    downloader().download(artifact(), dest()) { seen += it }
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    assertEquals(3, server.rangeRequests("/a.bin", 50_000))
    assertEquals(200_000L, seen.last())
    assertTrue(seen.all { it <= 200_000L }, "$seen")
  }

  @Test
  fun serverErrorsAreTriedAgain() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 150_000, Fault.UNAVAILABLE)
    downloader().download(artifact(), dest()) {}
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    assertEquals(2, server.rangeRequests("/a.bin", 150_000))
  }

  @Test
  fun aPieceThatKeepsFailingFailsTheDownload() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 0, *Array(4) { Fault.UNAVAILABLE })
    val e = refused()
    assertEquals(
      "Download of a.bin broke off: java.io.IOException: HTTP 503",
      e.reason,
    )
    assertIs<IOException>(e.cause)
    assertEquals(4, server.rangeRequests("/a.bin", 0))
  }

  @Test
  fun aShortPieceIsAFailedTry() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 0, *Array(4) { Fault.CUT })
    val e = refused()
    assertTrue(
      e.reason.startsWith("Download of a.bin broke off: "),
      e.reason,
    )
    assertIs<IOException>(e.cause)
  }

  @Test
  fun aPieceEndingEarlyIsAFailedTry() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 50_000, *Array(4) { Fault.SHORT })
    val e = refused()
    assertEquals(
      "Download of a.bin broke off: java.io.IOException: only 25000 of " +
        "50000 bytes",
      e.reason,
    )
  }

  @Test
  fun aLongerPieceIsAFailedTry() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 50_000, *Array(4) { Fault.EXTRA })
    val e = refused()
    assertEquals(
      "Download of a.bin broke off: java.io.IOException: more than the " +
        "50000 bytes asked for",
      e.reason,
    )
  }

  @Test
  fun aMissingFileFailsAtOnce() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 0, Fault.MISSING)
    assertEquals("Download of a.bin failed: HTTP 404", refused().reason)
    assertEquals(1, server.rangeRequests("/a.bin", 0))
  }

  @Test
  fun aServerIgnoringRangesFailsAtOnce() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 0, Fault.WHOLE)
    assertEquals("Download of a.bin failed: HTTP 200", refused().reason)
  }

  @Test
  fun aStalledPieceIsAbandonedAndFetchedAgain() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 50_000, Fault.STALL_BODY)
    var waited = false
    downloader().download(artifact(), dest()) {
      // Everything is in but the second half of the stalling piece.
      // Only then does time pass: the whole stall limit at once.
      if (it == 175_000L && !waited) {
        waited = true
        now += STALL
      }
    }
    assertTrue(waited)
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    assertEquals(2, server.rangeRequests("/a.bin", 50_000))
  }

  @Test
  fun noHeadersInTimeIsAFailedTry() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 100_000, Fault.STALL_HEADERS)
    var waited = false
    downloader().download(artifact(), dest()) {
      // The other pieces are in, and the server has the request that
      // it will not answer. Only then does time pass: the whole stall
      // limit at once.
      val asked = server.rangeRequests("/a.bin", 100_000) == 1
      if (it == 150_000L && asked && !waited) {
        waited = true
        now += STALL
      }
    }
    assertTrue(waited)
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    assertEquals(2, server.rangeRequests("/a.bin", 100_000))
  }

  @Test
  fun aPieceThatNeverGetsHeadersFailsTheDownload() {
    server.serve("/a.bin", bytes)
    server.fault(
      "/a.bin",
      100_000,
      Fault.STALL_HEADERS,
      Fault.STALL_HEADERS,
      Fault.STALL_HEADERS,
      Fault.STALL_HEADERS,
    )
    var waits = 0
    val e = assertFailsWith<Comp1337Exception> {
      downloader().download(artifact(), dest()) {
        // Each time the server has one more request that it will not
        // answer, the stall limit passes once more.
        val asked = server.rangeRequests("/a.bin", 100_000)
        if (it == 150_000L && asked == waits + 1) {
          waits += 1
          now += STALL
        }
      }
    }
    assertEquals(
      "Download of a.bin broke off: java.io.IOException: " +
        "no response headers for $STALL ms",
      e.reason,
    )
    assertEquals(4, waits)
    assertEquals(4, server.rangeRequests("/a.bin", 100_000))
    assertFalse(workersAlive())
  }

  @Test
  fun aRequestThatFailsIsTriedAgain() {
    server.serve("/a.bin", bytes)
    val flaky =
      FailingClient(http, "bytes=50000-99999", 1, IOException("boom"))
    Downloader(flaky, 3, PIECE, STALL) { now }
      .download(artifact(), dest()) {}
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    assertEquals(2, flaky.sent("bytes=50000-99999"))
    // The try that failed never reached the server.
    assertEquals(1, server.rangeRequests("/a.bin", 50_000))
  }

  @Test
  fun aRequestThatKeepsFailingFailsTheDownload() {
    server.serve("/a.bin", bytes)
    val dead =
      FailingClient(http, "bytes=50000-99999", 4, IOException("boom"))
    val e = refused(d = Downloader(dead, 3, PIECE, STALL) { now })
    assertEquals(
      "Download of a.bin broke off: java.io.IOException: " +
        "request failed: java.io.IOException: boom",
      e.reason,
    )
    assertEquals(4, dead.sent("bytes=50000-99999"))
    assertEquals(0, server.rangeRequests("/a.bin", 50_000))
  }

  @Test
  fun aSlowButSteadyPieceIsNotAbandoned() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 0, Fault.STEPPED)
    var quarters = 1
    downloader().download(artifact(), dest()) {
      // The other pieces are in, and so is the latest quarter of the
      // slow one. Now two thirds of the stall limit pass, and the next
      // quarter may come.
      if (quarters < 4 && it == 150_000L + quarters * 12_500L) {
        quarters += 1
        now += STALL * 2 / 3
        server.step()
      }
    }
    assertEquals(4, quarters)
    assertContentEquals(bytes, Files.readAllBytes(dest()))
    // Twice the stall limit went by in all, but never the limit
    // without bytes.
    assertEquals(2 * STALL, now)
    assertEquals(1, server.rangeRequests("/a.bin", 0))
  }

  @Test
  fun aFailureStopsTheOtherPiecesAtOnce() {
    server.serve("/a.bin", bytes)
    // The 404 comes once the two stalling pieces are under way, so it
    // is certain that there is something to stop. They get no more
    // bytes before the test is over: a download that waited for them
    // would not come back.
    server.fault("/a.bin", 0, Fault.LATE_MISSING)
    server.fault("/a.bin", 50_000, Fault.STALL_BODY)
    server.fault("/a.bin", 100_000, Fault.STALL_BODY)
    val client = ForwardingClient(http)
    val e = refused(d = Downloader(client, 3, PIECE, STALL) { now })
    assertEquals("Download of a.bin failed: HTTP 404", e.reason)
    assertEquals(1, server.rangeRequests("/a.bin", 50_000))
    assertEquals(1, server.rangeRequests("/a.bin", 100_000))
    assertEquals(0, server.rangeRequests("/a.bin", 150_000))
    // A stopped worker does not even make another request.
    assertEquals(1, client.sent("bytes=50000-99999"))
    assertEquals(1, client.sent("bytes=100000-149999"))
    assertEquals(3, client.sent.size)
  }

  @Test
  fun aFailureDoesNotWaitForPiecesWithoutHeaders() {
    server.serve("/a.bin", bytes)
    server.fault("/a.bin", 0, Fault.LATE_MISSING)
    server.fault("/a.bin", 50_000, Fault.STALL_HEADERS)
    server.fault("/a.bin", 100_000, Fault.STALL_HEADERS)
    val e = refused()
    assertEquals("Download of a.bin failed: HTTP 404", e.reason)
    assertEquals(1, server.rangeRequests("/a.bin", 50_000))
    assertEquals(1, server.rangeRequests("/a.bin", 100_000))
  }

  @Test
  fun cancellingDoesNotWaitForPiecesWithoutHeaders() {
    server.serve("/a.bin", bytes)
    for (start in listOf(0L, 50_000L, 100_000L)) {
      server.fault("/a.bin", start, Fault.STALL_HEADERS)
    }
    val cancel = IllegalStateException("cancelled")
    val e = assertFailsWith<IllegalStateException> {
      downloader().download(artifact(), dest()) {
        // The lookup and three pieces: every worker waits for headers.
        if (server.requests.size == 4) throw cancel
      }
    }
    assertSame(cancel, e)
    assertFalse(Files.exists(partial()))
    assertFalse(workersAlive())
  }

  @Test
  fun aCancelledDownloadReturnsOnlyWhenItsWorkersHaveEnded() {
    server.serve("/a.bin", bytes)
    for (start in listOf(0L, 50_000L, 100_000L)) {
      server.fault("/a.bin", start, Fault.STALL_HEADERS)
    }
    // Every worker takes 400 ms to come back from its interrupted
    // request, so one that is not waited for is still alive afterwards.
    val slow =
      Downloader(LingeringClient(http, 400), 3, PIECE, STALL) { now }
    val cancel = IllegalStateException("cancelled")
    val e = assertFailsWith<IllegalStateException> {
      slow.download(artifact(), dest()) {
        // The lookup and three pieces: every worker is in its request.
        if (server.requests.size == 4) throw cancel
      }
    }
    assertSame(cancel, e)
    assertFalse(workersAlive())
    assertFalse(Files.exists(partial()))
  }

  @Test
  fun cancellingDoesNotWaitForPiecesThatStall() {
    server.serve("/a.bin", bytes)
    for (start in listOf(0L, 50_000L, 100_000L)) {
      server.fault("/a.bin", start, Fault.STALL_BODY)
    }
    val cancel = IllegalStateException("cancelled")
    val e = assertFailsWith<IllegalStateException> {
      downloader().download(artifact(), dest()) {
        // Every piece has its first half and waits for the second.
        if (it == 75_000L) throw cancel
      }
    }
    assertSame(cancel, e)
    assertFalse(Files.exists(partial()))
    assertFalse(workersAlive())
  }

  @Test
  fun unreachableServerIsRefused() {
    val a = artifact()
    server.close()
    val e = refused(a)
    assertTrue(
      e.reason.startsWith("Cannot reach ${a.url}: "),
      e.reason,
    )
    assertIs<IOException>(e.cause)
  }

  @Test
  fun progressCanAbortTheDownload() {
    server.serve("/a.bin", bytes)
    for (start in listOf(0L, 50_000L, 100_000L)) {
      server.fault("/a.bin", start, Fault.STALL_BODY)
    }
    val cancel = IllegalStateException("cancelled")
    val e = assertFailsWith<IllegalStateException> {
      downloader().download(artifact(), dest()) { throw cancel }
    }
    assertSame(cancel, e)
    assertFalse(Files.exists(dest()))
    assertFalse(Files.exists(partial()))
    assertFalse(workersAlive())
    // Nothing is fetched after the cancel: no retry, no fourth piece.
    assertTrue(ranges().size <= 3, "${ranges()}")
    assertTrue(server.requests.size <= 4, "${server.requests.size}")
  }

  @Test
  fun openRangesTrackStallsAndCloseQuietly() {
    var now = 1_000L
    var closed = 0
    val range = OpenRange({ closed += 1 }, { now }, 1_000)
    assertFalse(range.stalledAt(1_299, 300))
    assertTrue(range.stalledAt(1_300, 300))
    now = 2_000
    range.touch()
    assertFalse(range.stalledAt(2_299, 300))
    assertTrue(range.stalledAt(2_300, 300))
    assertFalse(range.abandoned)
    range.close()
    assertEquals(1, closed)
    assertTrue(range.abandoned)
    // The time it counts from is the one it is given, not the clock's.
    assertTrue(OpenRange({}, { 9_000 }, 500).stalledAt(800, 300))
    OpenRange({ throw IOException("already broken") }, { 0 }, 0).close()
  }

  private companion object {
    const val PIECE = 50_000L

    /**
     * The stall limit of most tests. As the HTTP client's wait for
     * headers it is real time, and long enough never to run out.
     */
    const val STALL = 60_000L
  }
}
