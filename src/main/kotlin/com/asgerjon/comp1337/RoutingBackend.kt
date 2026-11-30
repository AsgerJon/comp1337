package com.asgerjon.comp1337

/**
 * Sends requests to the configured server: in external mode with what
 * [external] adds (the API token), in managed mode to the managed
 * llama-server, starting it first.
 */
class RoutingBackend(
  private val client: ModelBackend,
  private val managed: EndpointResolver,
  private val external: EndpointResolver,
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
    if (config.mode != ServerMode.MANAGED) return external.resolve(config)
    return managed.resolve(config)
  }
}
