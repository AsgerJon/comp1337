package com.asgerjon.comp1337

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** A loopback HTTP server that records requests and replies on cue. */
class FakeModelServer : AutoCloseable {
  /** One recorded request. */
  class Seen(
    val method: String,
    val path: String,
    val contentType: String?,
    val authorization: String?,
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

  @Volatile var status: Int = 200
  @Volatile var reply: String = "{}"
  @Volatile var delayMs: Long = 0

  val requests: MutableList<Seen> = CopyOnWriteArrayList()
  val routes: MutableMap<String, Reply> = ConcurrentHashMap()

  private val pool: ExecutorService = Executors.newCachedThreadPool()
  private val server: HttpServer = HttpServer.create(
    InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
    0,
  )

  init {
    server.createContext("/") { exchange ->
      exchange.use {
        val body = it.requestBody.readAllBytes().decodeToString()
        val path = it.requestURI.path
        requests += Seen(
          it.requestMethod,
          path,
          it.requestHeaders.getFirst("Content-Type"),
          it.requestHeaders.getFirst("Authorization"),
          body,
        )
        Thread.sleep(delayMs)
        val r = routes[path] ?: Reply(
          status,
          reply.encodeToByteArray(),
          emptyMap(),
          -1,
        )
        r.headers.forEach { (k, v) -> it.responseHeaders.add(k, v) }
        val declared = r.declaredLength
        val length = if (declared >= 0) declared else r.body.size.toLong()
        it.sendResponseHeaders(r.status, if (length == 0L) -1 else length)
        it.responseBody.write(r.body)
      }
    }
    server.executor = pool
    server.start()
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
    server.stop(0)
    pool.shutdownNow()
  }
}
