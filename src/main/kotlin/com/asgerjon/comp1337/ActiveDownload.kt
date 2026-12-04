package com.asgerjon.comp1337

/** The download in progress: for which [model], and how far it is. */
class ActiveDownload(
  val model: ManagedModel,
  val done: Long,
  val total: Long,
)
