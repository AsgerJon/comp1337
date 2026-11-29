package com.asgerjon.comp1337

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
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
    val body: String,
  )

  @Volatile var status: Int = 200
  @Volatile var reply: String = "{}"
  @Volatile var delayMs: Long = 0

  val requests: MutableList<Seen> = CopyOnWriteArrayList()

  private val pool: ExecutorService = Executors.newCachedThreadPool()
  private val server: HttpServer = HttpServer.create(
    InetSocketAddress(InetAddress.getLoopbackAddress(), 0),
    0,
  )

  init {
    server.createContext("/") { exchange ->
      exchange.use {
        val body = it.requestBody.readAllBytes().decodeToString()
        requests += Seen(
          it.requestMethod,
          it.requestURI.path,
          it.requestHeaders.getFirst("Content-Type"),
          body,
        )
        Thread.sleep(delayMs)
        val bytes = reply.encodeToByteArray()
        it.sendResponseHeaders(status, bytes.size.toLong())
        it.responseBody.write(bytes)
      }
    }
    server.executor = pool
    server.start()
  }

  val port: Int get() = server.address.port

  val endpoint: String get() = "http://127.0.0.1:$port/v1"

  override fun close() {
    server.stop(0)
    pool.shutdownNow()
  }
}
