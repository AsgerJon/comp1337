package com.asgerjon.comp1337

/**
 * Sends requests to the configured server: as-is in external mode, or
 * to the managed llama-server (starting it first) in managed mode.
 */
class RoutingBackend(
  private val client: ModelBackend,
  private val managed: EndpointResolver,
) : ModelBackend {
  override fun complete(
    prefix: String,
    suffix: String,
    config: CompletionConfig,
  ): String? = client.complete(prefix, suffix, route(config))

  override fun warmupOnce(config: CompletionConfig): Boolean =
    client.warmupOnce(route(config))

  private fun route(config: CompletionConfig): CompletionConfig {
    if (config.mode != ServerMode.MANAGED) return config
    return config.withManagedEndpoint(managed.endpoint(config))
  }
}
