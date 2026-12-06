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
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLParameters

/**
 * An [HttpClient] that hands everything to [real] and notes, in [sent],
 * the "Range" header of every request it was asked to send without
 * waiting for the answer. A request counts here the moment the caller
 * makes it, whether or not it ever reaches a server. The clients that
 * misbehave on purpose build on this one.
 */
open class ForwardingClient(private val real: HttpClient) : HttpClient() {
  val sent: MutableList<String> = CopyOnWriteArrayList()

  /** How many requests for [range] the caller made. */
  fun sent(range: String): Int = sent.count { it == range }

  override fun <T> send(
    request: HttpRequest,
    handler: HttpResponse.BodyHandler<T>,
  ): HttpResponse<T> = real.send(request, handler)

  override fun <T> sendAsync(
    request: HttpRequest,
    handler: HttpResponse.BodyHandler<T>,
  ): CompletableFuture<HttpResponse<T>> {
    sent += request.headers().firstValue("Range").orElse("")
    return real.sendAsync(request, handler)
  }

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
