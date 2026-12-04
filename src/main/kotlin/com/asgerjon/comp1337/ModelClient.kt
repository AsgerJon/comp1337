package com.asgerjon.comp1337

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Blocking HTTP client for the local model server, sending the config's
 * API key, if any, as a Bearer token. Interrupting the calling thread
 * aborts the exchange and closes the connection, so servers that watch
 * for disconnects (llama-server) stop generating.
 * Coroutine callers wrap it in `runInterruptible`.
 */
class ModelClient(private val warmupTimeoutMs: Int) :
  ModelBackend, AutoCloseable {
  // HTTP/1.1: plain-http HTTP/2 would add an h2c upgrade to every call.
  private val http = HttpClient.newBuilder()
    .version(HttpClient.Version.HTTP_1_1)
    .connectTimeout(Duration.ofSeconds(2))
    .build()

  private val warmedUp = AtomicBoolean(false)

  /** Aborts requests in flight and stops the HTTP client's threads. */
  override fun close() {
    http.shutdownNow()
  }

  /**
   * Returns the raw completion, or null if the server did not answer
   * within the configured timeout. Raises [Comp1337Exception] on
   * transport errors, non-2xx responses and malformed bodies.
   */
  override fun complete(
    prompt: Prompt,
    config: CompletionConfig,
  ): Completion? =
    request(prompt, config, config.timeoutMs)

  /**
   * Sends one throwaway request per client so the server loads the model
   * before the first real keystroke, with its own generous timeout since
   * a JIT model load can take several seconds. Returns false without a
   * request if a warmup was already attempted.
   */
  override fun warmupOnce(
    prompt: Prompt,
    config: CompletionConfig,
  ): Boolean {
    if (!warmedUp.compareAndSet(false, true)) return false
    request(prompt, config, warmupTimeoutMs)
      ?: throw Comp1337Exception(
        "Warmup got no answer within $warmupTimeoutMs ms from " +
          config.endpoint
      )
    return true
  }

  /**
   * Lets the next [warmupOnce] send a request again, as is right after
   * the server was restarted or the settings changed.
   */
  fun rearm() {
    warmedUp.set(false)
  }

  private fun request(
    prompt: Prompt,
    config: CompletionConfig,
    timeoutMs: Int,
  ): Completion? {
    val url = config.endpoint + ModelProtocol.path(config.backend)
    val body = ModelProtocol.body(prompt, config).toString()
    val builder = HttpRequest.newBuilder(URI.create(url))
      .timeout(Duration.ofMillis(timeoutMs.toLong()))
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(body))
    if (config.apiKey.isNotEmpty()) {
      builder.header("Authorization", "Bearer ${config.apiKey}")
    }
    val request = builder.build()
    val response = try {
      http.send(request, HttpResponse.BodyHandlers.ofString())
    } catch (_: HttpTimeoutException) {
      return null
    } catch (e: IOException) {
      throw Comp1337Exception("Cannot reach $url: $e", e)
    }
    val status = response.statusCode()
    // HttpClient never surfaces 1xx as a final status.
    if (status / 100 != 2) {
      val hint = if (status == 401 && config.mode == ServerMode.EXTERNAL) {
        ". Set the token it expects under Settings | Tools | comp1337 " +
          "| External server | API token"
      } else {
        ""
      }
      throw Comp1337Exception(
        "HTTP $status from $url: " +
          ModelProtocol.snippet(response.body()) + hint
      )
    }
    return ModelProtocol.parse(config.backend, response.body())
  }
}
