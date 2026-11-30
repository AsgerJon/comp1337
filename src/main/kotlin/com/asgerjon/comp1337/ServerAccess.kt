package com.asgerjon.comp1337

/**
 * How to talk to a ready managed llama-server: its [endpoint], the
 * [apiKey] it demands as a Bearer token, and when it became ready
 * ([readyAtMs], by the supervisor's ticker).
 */
class ServerAccess(
  val endpoint: String,
  val apiKey: String,
  val readyAtMs: Long,
)
