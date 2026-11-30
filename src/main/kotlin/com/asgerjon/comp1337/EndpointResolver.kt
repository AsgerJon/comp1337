package com.asgerjon.comp1337

/** Supplies the managed server's endpoint, starting it if needed. */
fun interface EndpointResolver {
  fun endpoint(config: CompletionConfig): String
}
