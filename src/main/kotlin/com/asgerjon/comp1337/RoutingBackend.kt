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
    prompt: Prompt,
    config: CompletionConfig,
  ): Completion? =
    client.complete(prompt, route(config))

  override fun warmupOnce(
    prompt: Prompt,
    config: CompletionConfig,
  ): Boolean = client.warmupOnce(prompt, route(config))

  private fun route(config: CompletionConfig): CompletionConfig {
    if (config.mode != ServerMode.MANAGED) return config
    return managed.resolve(config)
  }
}
