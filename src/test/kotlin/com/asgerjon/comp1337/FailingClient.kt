package com.asgerjon.comp1337

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger

/**
 * A [ForwardingClient] whose first [times] requests for [range] fail
 * with [failure] without reaching any server, as a connection that
 * cannot be made does. Every other request goes through.
 */
class FailingClient(
  real: HttpClient,
  private val range: String,
  times: Int,
  private val failure: Exception,
) : ForwardingClient(real) {
  private val left = AtomicInteger(times)

  override fun <T> sendAsync(
    request: HttpRequest,
    handler: HttpResponse.BodyHandler<T>,
  ): CompletableFuture<HttpResponse<T>> {
    val asked = request.headers().firstValue("Range").orElse("")
    if (asked == range && left.getAndDecrement() > 0) {
      sent += asked
      return CompletableFuture.failedFuture(failure)
    }
    return super.sendAsync(request, handler)
  }
}
