package com.asgerjon.comp1337

import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.concurrent.CompletableFuture

/**
 * A [ForwardingClient] whose requests take [lingerMs] to cancel, as
 * unwinding may on a busy machine. A worker that cancels its request
 * because it was interrupted is alive that much longer, which makes
 * "the download waited for its workers" something a test can see.
 */
class LingeringClient(
  real: HttpClient,
  private val lingerMs: Long,
) : ForwardingClient(real) {
  override fun <T> sendAsync(
    request: HttpRequest,
    handler: HttpResponse.BodyHandler<T>,
  ): CompletableFuture<HttpResponse<T>> {
    val answer = super.sendAsync(request, handler)
    val slow = object : CompletableFuture<HttpResponse<T>>() {
      override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
        // The caller's interrupt is used up, so this sleep runs out.
        Thread.sleep(lingerMs)
        answer.cancel(mayInterruptIfRunning)
        return super.cancel(mayInterruptIfRunning)
      }
    }
    answer.whenComplete { response, failure ->
      if (failure != null) {
        slow.completeExceptionally(failure)
      } else {
        slow.complete(response)
      }
    }
    return slow
  }
}
