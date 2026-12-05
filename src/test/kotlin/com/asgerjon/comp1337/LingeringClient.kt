package com.asgerjon.comp1337

import java.net.Authenticator
import java.net.CookieHandler
import java.net.ProxySelector
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Optional
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters

/**
 * An [HttpClient] that hands everything to [real], except that a call
 * broken off by an interrupt takes [lingerMs] longer to come back, as
 * unwinding may on a busy machine. It makes "the download waited for
 * its workers" something a test can see.
 */
class LingeringClient(
  private val real: HttpClient,
  private val lingerMs: Long,
) : HttpClient() {
  override fun <T> send(
    request: HttpRequest,
    handler: HttpResponse.BodyHandler<T>,
  ): HttpResponse<T> {
    try {
      return real.send(request, handler)
    } catch (e: InterruptedException) {
      // The exception cleared the interrupt, so this sleep runs out.
      Thread.sleep(lingerMs)
      throw e
    }
  }

  override fun <T> sendAsync(
    request: HttpRequest,
    handler: HttpResponse.BodyHandler<T>,
  ): CompletableFuture<HttpResponse<T>> = real.sendAsync(request, handler)

  override fun <T> sendAsync(
    request: HttpRequest,
    handler: HttpResponse.BodyHandler<T>,
    push: HttpResponse.PushPromiseHandler<T>?,
  ): CompletableFuture<HttpResponse<T>> =
    real.sendAsync(request, handler, push)

  override fun cookieHandler(): Optional<CookieHandler> =
    real.cookieHandler()

  override fun connectTimeout(): Optional<Duration> = real.connectTimeout()

  override fun followRedirects(): Redirect = real.followRedirects()

  override fun proxy(): Optional<ProxySelector> = real.proxy()

  override fun sslContext(): SSLContext = real.sslContext()

  override fun sslParameters(): SSLParameters = real.sslParameters()

  override fun authenticator(): Optional<Authenticator> =
    real.authenticator()

  override fun version(): Version = real.version()

  override fun executor(): Optional<Executor> = real.executor()
}
