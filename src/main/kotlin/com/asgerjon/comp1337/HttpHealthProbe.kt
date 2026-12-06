package com.asgerjon.comp1337

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Polls llama-server's `/health`: 200 means ready, 503 means the model
 * is still loading, a refused connection or no answer within
 * [timeoutMs] means the port is not open yet.
 */
class HttpHealthProbe(
  private val http: HttpClient,
  private val timeoutMs: Long,
) : HealthProbe {
  override fun isReady(endpoint: String): Boolean {
    val url = "$endpoint/health"
    val request = HttpRequest.newBuilder(URI.create(url))
      .timeout(Duration.ofMillis(timeoutMs))
      .build()
    val status = try {
      http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
    } catch (_: IOException) {
      return false
    }
    if (status == 200) return true
    if (status == 503) return false
    throw Comp1337Exception(
      "HTTP $status from $url; the managed port is not llama-server"
    )
  }
}
