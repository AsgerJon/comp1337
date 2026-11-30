package com.asgerjon.comp1337

/**
 * A pinned download: the exact bytes at [url] must be [size] long and
 * hash to [sha256] (lowercase hex), or the download is refused.
 */
class Artifact(
  val url: String,
  val fileName: String,
  val size: Long,
  val sha256: String,
)
