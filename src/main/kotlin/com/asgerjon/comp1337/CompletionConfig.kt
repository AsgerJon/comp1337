package com.asgerjon.comp1337

import java.net.InetAddress
import java.net.URI
import java.net.URISyntaxException
import java.net.UnknownHostException

/**
 * Validated, immutable snapshot of [Comp1337Settings.State]. Building one
 * raises [Comp1337Exception] on any invalid value instead of guessing.
 * [apiKey] is always empty here; the managed server's key and the
 * external server's token are added per request.
 */
data class CompletionConfig(
  val enabled: Boolean,
  val mode: ServerMode,
  val managedModel: ManagedModel,
  val useGpu: Boolean,
  val recordFeedback: Boolean,
  val recordWords: Boolean,
  val useHistory: Boolean,
  val historyChars: Int,
  val keepSeconds: Int,
  val backend: Backend,
  val endpoint: String,
  val apiKey: String,
  val model: String,
  val fimTemplate: FimTemplate,
  val maxTokens: Int,
  val prefixChars: Int,
  val suffixChars: Int,
  val timeoutMs: Int,
  val debounceMs: Int,
) {
  /**
   * Characters of history that fit in front of the prompt: the setting,
   * capped in managed mode so the library leaves the model's context
   * [HISTORY_RESERVE_TOKENS] for the code around the caret and the
   * answer, at a conservative 3 characters per token.
   */
  val historyBudget: Int
    get() {
      if (mode != ServerMode.MANAGED) return historyChars
      val room = (managedModel.contextTokens - HISTORY_RESERVE_TOKENS) * 3
      return minOf(historyChars, room)
    }

  /** The model that answers: the managed id, or the external model id. */
  val modelName: String
    get() = if (mode == ServerMode.MANAGED) managedModel.id else model

  /**
   * This config aimed at the managed llama-server at [endpoint], which
   * wants [apiKey], with [timeoutMs] in place of the configured timeout.
   */
  fun withManagedEndpoint(
    endpoint: String,
    apiKey: String,
    timeoutMs: Int,
  ): CompletionConfig = copy(
    backend = Backend.LLAMACPP,
    endpoint = endpoint,
    apiKey = apiKey,
    timeoutMs = timeoutMs,
  )

  /**
   * This config sending [apiKey] as its Bearer token, where "" sends
   * none. Raises [Comp1337Exception] if it could not be sent.
   */
  fun withApiKey(apiKey: String): CompletionConfig {
    apiKeyProblem(apiKey)?.let { throw Comp1337Exception(it) }
    return copy(apiKey = apiKey)
  }

  companion object {
    val MAX_TOKENS_RANGE: IntRange = 1..1024
    val PREFIX_CHARS_RANGE: IntRange = 0..64_000
    val SUFFIX_CHARS_RANGE: IntRange = 0..64_000
    val TIMEOUT_MS_RANGE: IntRange = 100..60_000
    val DEBOUNCE_MS_RANGE: IntRange = 0..2_000
    val KEEP_SECONDS_RANGE: IntRange = 1..600
    val HISTORY_CHARS_RANGE: IntRange = 1_000..300_000

    /** Context tokens kept free of history in managed mode. */
    const val HISTORY_RESERVE_TOKENS: Int = 4_096

    private const val DIGITS = "0123456789"

    /**
     * Validates the persisted settings into a snapshot. The external
     * server fields are only checked in external mode, where they are
     * used; managed mode fills in its own endpoint per request.
     */
    fun from(s: Comp1337Settings.State): CompletionConfig {
      val mode = ServerMode.fromId(s.mode)
      val external = mode == ServerMode.EXTERNAL
      if (external) {
        endpointProblem(s.endpoint)?.let { throw Comp1337Exception(it) }
      }
      val backend = Backend.fromId(s.backend)
      if (external && backend == Backend.OPENAI && s.model.isBlank()) {
        throw Comp1337Exception("Model id is required for 'openai'")
      }
      return CompletionConfig(
        enabled = s.enabled,
        mode = mode,
        managedModel = ManagedModel.fromId(s.managedModel),
        useGpu = s.useGpu,
        recordFeedback = s.recordFeedback,
        recordWords = s.recordWords,
        useHistory = s.useHistory,
        historyChars =
          inRange("History (chars)", s.historyChars, HISTORY_CHARS_RANGE),
        keepSeconds =
          inRange("Keep time (s)", s.keepSeconds, KEEP_SECONDS_RANGE),
        backend = backend,
        endpoint = s.endpoint.trim().trimEnd('/'),
        apiKey = "",
        model = s.model.trim(),
        fimTemplate = FimTemplate.fromId(s.fimTemplate),
        maxTokens = inRange("Max tokens", s.maxTokens, MAX_TOKENS_RANGE),
        prefixChars =
          inRange("Context (chars)", s.prefixChars, PREFIX_CHARS_RANGE),
        suffixChars =
          inRange(
            "Code after the caret (chars)",
            s.suffixChars,
            SUFFIX_CHARS_RANGE,
          ),
        timeoutMs = inRange("Timeout (ms)", s.timeoutMs, TIMEOUT_MS_RANGE),
        debounceMs =
          inRange("Debounce (ms)", s.debounceMs, DEBOUNCE_MS_RANGE),
      )
    }

    /**
     * Returns why [endpoint] is unacceptable, or null when it is an
     * http(s) URL whose host is loopback. Host names other than
     * `localhost` are rejected without a DNS lookup, so a typo can never
     * send source code off the machine.
     */
    fun endpointProblem(endpoint: String): String? {
      val uri = try {
        URI(endpoint.trim())
      } catch (e: URISyntaxException) {
        return "Endpoint is not a valid URL: ${e.reason}"
      }
      val scheme = uri.scheme
      val web = "http".equals(scheme, ignoreCase = true) ||
        "https".equals(scheme, ignoreCase = true)
      if (!web) return "Endpoint must start with http:// or https://"
      val rawHost = uri.host ?: return "Endpoint has no host"
      val host = rawHost.removeSurrounding("[", "]")
      if (!isLoopbackHost(host)) {
        return "Endpoint host '$host' is not loopback; use 127.0.0.1, " +
          "[::1] or localhost"
      }
      return null
    }

    /**
     * Returns why [token] cannot go in an Authorization header, or null
     * if it is empty or all visible ASCII. Spaces and control characters
     * would split or break the header. The token itself is never quoted.
     */
    fun apiKeyProblem(token: String): String? {
      for (c in token) {
        if (c < '!' || c > '~') {
          return "API token may only hold visible ASCII characters, " +
            "without spaces"
        }
      }
      return null
    }

    private fun isLoopbackHost(host: String): Boolean {
      if (host.equals("localhost", ignoreCase = true)) return true
      // URI only yields a host containing ':' for a bracketed literal it
      // has already validated, and getByName never resolves a literal.
      // It does look up the network interface that a literal may name
      // after a '%', and raises when there is none of that name.
      if (host.contains(':')) {
        return try {
          InetAddress.getByName(host).isLoopbackAddress
        } catch (e: UnknownHostException) {
          false
        }
      }
      // URI treats any dotted run of 1-3 digit groups as IPv4 and only
      // returns it as a host if it is a valid quad of 0..255 values.
      // Anything else here is a host name ("127.0.0.a", "127.0000.0.1",
      // or "127." with nothing after the dot, which URI lets through as
      // a name) that the HTTP client would resolve via DNS, so it is
      // refused.
      for (octet in host.split('.')) {
        if (octet.isEmpty() || octet.length > 3) return false
        for (c in octet) {
          if (DIGITS.indexOf(c) < 0) return false
        }
      }
      return host.startsWith("127.")
    }

    private fun inRange(name: String, value: Int, range: IntRange): Int {
      if (value !in range) {
        throw Comp1337Exception(
          "$name is $value; must be in ${range.first}..${range.last}"
        )
      }
      return value
    }
  }
}
