package com.asgerjon.comp1337

/** Aims a managed-mode config at the running llama-server. */
fun interface EndpointResolver {
  /** [config] with the server's endpoint, starting it if needed. */
  fun resolve(config: CompletionConfig): CompletionConfig
}
