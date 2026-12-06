package com.asgerjon.comp1337

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore

/**
 * A loopback HTTP server that records requests and replies on cue. A
 * plain 200 route also answers range requests ("Range: bytes=a-b") with
 * 206 and that slice, misbehaving as [faults] say.
 *
 * It keeps no time of its own. A request that is to hang hangs until
 * the test calls [release], and one that is to come in parts sends a
 * part for each [step], so what a test sees depends on what it did and
 * not on how fast the machine is. The one exception is [delayMs].
 */
class FakeModelServer : AutoCloseable {
  /** One recorded request. */
  class Seen(
    val method: String,
    val path: String,
    val contentType: String?,
    val authorization: String?,
    val range: String?,
    val body: String,
  )

  /**
   * A canned reply for one path. A [declaredLength] above the body size
   * makes the server cut the connection mid-body.
   */
  class Reply(
    val status: Int,
    val body: ByteArray,
    val headers: Map<String, String>,
    val declaredLength: Long,
  )

  /** A misbehaviour for one range request. */
  enum class Fault {
    /** Sends half the slice, then closes the connection. */
    CUT,

    /** Sends no headers before [release]. */
    STALL_HEADERS,

    /** Sends half the slice, and the rest only after [release]. */
    STALL_BODY,

    /** Sends a quarter of the slice, and one more for every [step]. */
    STEPPED,

    /** Sends one byte more than asked for. */
    EXTRA,

    /** Sends half the slice without a length, then ends normally. */
    SHORT,

    /** Answers 503. */
    UNAVAILABLE,

    /** Answers 404. */
    MISSING,

    /**
     * Answers 404, but not before every other queued fault has been
     * met: the requests those are for are under way by then, however
     * slowly the client's threads get going.
     */
    LATE_MISSING,

    /** Ignores the range and sends the whole file with 200. */
    WHOLE,

    /** Answers 403, as an expired signed address does. */
    FORBIDDEN,
  }

  @Volatile var status: Int = 200
  @Volatile var reply: String = "{}"

  /**
   * How long every answer is held back. Only for a test that needs an
   * answer to come later than some limit of the client; an answer that
   * is never to come is a matter for [hold].
   */
  @Volatile var delayMs: Long = 0

  /** Whether every request hangs, once recorded, until [release]. */
  @Volatile var hold: Boolean = false

  private val released = CountDownLatch(1)
  private val steps = Semaphore(0)

  val requests: MutableList<Seen> = CopyOnWriteArrayList()

  /** The most requests the server was handling at one time. */
  @Volatile var mostAtOnce: Int = 0

  private var atOnce = 0
  val routes: MutableMap<String, Reply> = ConcurrentHashMap()

  /**
   * Redirects by path, like a site sending downloads to its CDN: each
   * answer points at the target with a fresh "?sig=N", as signed
   * addresses do.
   */
  val redirects: MutableMap<String, String> = ConcurrentHashMap()

  private var signatures = 0

  /**
   * Faults for range requests, by "path@start": each request for that
   * slice takes the next one; with none left it is served normally.
   */
  val faults: MutableMap<String, ArrayDeque<Fault>> = ConcurrentHashMap()

  private val pool: ExecutorService = Executors.newCachedThreadPool()
  private val server: HttpServer = HttpServer.create(
    InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
    0,
  )

  init {
    server.createContext("/") { exchange ->
      synchronized(this) {
        atOnce += 1
        mostAtOnce = maxOf(mostAtOnce, atOnce)
      }
      try {
        handle(exchange)
      } finally {
        synchronized(this) { atOnce -= 1 }
      }
    }
    server.executor = pool
    server.start()
  }

  private fun handle(exchange: HttpExchange) {
    exchange.use {
      val body = it.requestBody.readAllBytes().decodeToString()
      val path = it.requestURI.path
      val range = it.requestHeaders.getFirst("Range")
      requests += Seen(
        it.requestMethod,
        path,
        it.requestHeaders.getFirst("Content-Type"),
        it.requestHeaders.getFirst("Authorization"),
        range,
        body,
      )
      Thread.sleep(delayMs)
      if (hold) released.await()
      val to = redirects[path]
      if (to != null) {
        val sig = synchronized(this) { ++signatures }
        it.responseHeaders.add("Location", url("$to?sig=$sig"))
        it.sendResponseHeaders(302, -1)
        return
      }
      val r = routes[path] ?: Reply(
        status,
        reply.encodeToByteArray(),
        emptyMap(),
        -1,
      )
      if (range != null && r.status == 200 && r.declaredLength < 0) {
        serveRange(it, path, r.body, range)
        return
      }
      r.headers.forEach { (k, v) -> it.responseHeaders.add(k, v) }
      val declared = r.declaredLength
      val length = if (declared >= 0) declared else r.body.size.toLong()
      it.sendResponseHeaders(r.status, if (length == 0L) -1 else length)
      it.responseBody.write(r.body)
    }
  }

  /** Lets every request go on that hangs, now and from now on. */
  fun release() {
    released.countDown()
  }

  /** Lets one [Fault.STEPPED] answer send its next quarter. */
  fun step() {
    steps.release()
  }

  /** Queues [faults] for range requests of [path] starting at [start]. */
  fun fault(path: String, start: Long, vararg faults: Fault) {
    this.faults["$path@$start"] = ArrayDeque(faults.toList())
  }

  /** Queues [faults] for the one-byte lookups ("bytes=0-0") of [path]. */
  fun faultLookup(path: String, vararg faults: Fault) {
    this.faults["$path@lookup"] = ArrayDeque(faults.toList())
  }

  /** The range requests seen for [path] starting at [start]. */
  fun rangeRequests(path: String, start: Long): Int = requests.count {
    it.path == path && it.range != LOOKUP &&
      it.range?.startsWith("bytes=$start-") == true
  }

  private fun serveRange(
    x: HttpExchange,
    path: String,
    whole: ByteArray,
    header: String,
  ) {
    val (a, b) = header.removePrefix("bytes=").split("-").map { it.toInt() }
    val key = if (header == LOOKUP) "$path@lookup" else "$path@$a"
    val fault = synchronized(faults) { faults[key]?.removeFirstOrNull() }
    val slice = whole.copyOfRange(a, b + 1)
    try {
      when (fault) {
        Fault.UNAVAILABLE -> x.sendResponseHeaders(503, -1)
        Fault.MISSING -> x.sendResponseHeaders(404, -1)
        Fault.LATE_MISSING -> {
          awaitOtherFaults()
          x.sendResponseHeaders(404, -1)
        }
        Fault.FORBIDDEN -> x.sendResponseHeaders(403, -1)
        Fault.WHOLE -> {
          x.sendResponseHeaders(200, whole.size.toLong())
          x.responseBody.write(whole)
        }
        Fault.STALL_HEADERS -> {
          released.await()
          send(x, a, b, whole.size, slice)
        }
        Fault.CUT -> {
          sendHeaders(x, a, b, whole.size, slice.size)
          x.responseBody.write(slice, 0, slice.size / 2)
        }
        Fault.STALL_BODY -> {
          sendHeaders(x, a, b, whole.size, slice.size)
          x.responseBody.write(slice, 0, slice.size / 2)
          x.responseBody.flush()
          released.await()
          x.responseBody.write(slice, slice.size / 2, slice.size / 2)
        }
        Fault.STEPPED -> {
          sendHeaders(x, a, b, whole.size, slice.size)
          val part = slice.size / 4
          for (i in 0 until 4) {
            if (i > 0) steps.acquire()
            val len = if (i == 3) slice.size - 3 * part else part
            x.responseBody.write(slice, i * part, len)
            x.responseBody.flush()
          }
        }
        Fault.EXTRA -> send(x, a, b, whole.size, slice + byteArrayOf(0))
        Fault.SHORT -> {
          x.responseHeaders.add("Content-Range", "bytes $a-$b/${whole.size}")
          x.sendResponseHeaders(206, 0)
          x.responseBody.write(slice, 0, slice.size / 2)
        }
        null -> send(x, a, b, whole.size, slice)
      }
    } catch (_: IOException) {
      // The client gave up on this request, as the tests intend.
    }
  }

  /** Waits until no queued fault is left, however long that takes. */
  private fun awaitOtherFaults() {
    while (true) {
      val met = synchronized(faults) { faults.values.all { it.isEmpty() } }
      if (met) return
      Thread.sleep(5)
    }
  }

  private fun sendHeaders(
    x: HttpExchange,
    a: Int,
    b: Int,
    total: Int,
    n: Int,
  ) {
    x.responseHeaders.add("Content-Range", "bytes $a-$b/$total")
    x.sendResponseHeaders(206, n.toLong())
  }

  private fun send(
    x: HttpExchange,
    a: Int,
    b: Int,
    total: Int,
    data: ByteArray,
  ) {
    sendHeaders(x, a, b, total, data.size)
    x.responseBody.write(data)
  }

  val port: Int get() = server.address.port

  val endpoint: String get() = "http://127.0.0.1:$port/v1"

  /** Absolute URL of [path] on this server. */
  fun url(path: String): String = "http://127.0.0.1:$port$path"

  /** Serves [bytes] at [path] with status 200. */
  fun serve(path: String, bytes: ByteArray) {
    routes[path] = Reply(200, bytes, emptyMap(), -1)
  }

  override fun close() {
    // Whatever still hangs goes on and finds its connection closed.
    release()
    steps.release(LEFT_OVER_STEPS)
    server.stop(0)
    pool.shutdownNow()
  }

  companion object {
    /** The range a download asks for first, to find the file. */
    const val LOOKUP: String = "bytes=0-0"

    /** More steps than any answer still waits for at the end. */
    private const val LEFT_OVER_STEPS = 100
  }
}
