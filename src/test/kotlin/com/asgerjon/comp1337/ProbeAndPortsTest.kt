package com.asgerjon.comp1337

import java.net.InetAddress
import java.net.ServerSocket
import java.net.http.HttpClient
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProbeAndPortsTest {
  private val server = FakeModelServer()
  private val probe = HttpHealthProbe(HttpClient.newHttpClient())
  private val base: String get() = server.url("")

  @AfterTest
  fun stop() {
    server.close()
  }

  private fun health(status: Int) {
    server.routes["/health"] =
      FakeModelServer.Reply(status, "{}".encodeToByteArray(), emptyMap(), -1)
  }

  @Test
  fun okMeansReady() {
    health(200)
    assertTrue(probe.isReady(base))
    assertEquals("/health", server.requests.single().path)
    assertEquals("GET", server.requests.single().method)
  }

  @Test
  fun serviceUnavailableMeansStillLoading() {
    health(503)
    assertFalse(probe.isReady(base))
  }

  @Test
  fun aClosedPortMeansNotYetListening() {
    val url = base
    server.close()
    assertFalse(probe.isReady(url))
  }

  @Test
  fun anythingElseIsNotLlamaServer() {
    health(404)
    val e = assertFailsWith<Comp1337Exception> { probe.isReady(base) }
    assertEquals(
      "HTTP 404 from $base/health; the managed port is not llama-server",
      e.reason,
    )
  }

  @Test
  fun loopbackPortsAreFreeToBind() {
    val port = LoopbackPorts.next()
    assertTrue(port in 1..65_535)
    ServerSocket(port, 0, InetAddress.getLoopbackAddress()).close()
  }
}
