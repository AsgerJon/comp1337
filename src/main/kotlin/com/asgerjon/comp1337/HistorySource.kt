package com.asgerjon.comp1337

/** Supplies the history library that goes in front of every prompt. */
fun interface HistorySource {
  fun files(config: CompletionConfig): List<HistoryFile>
}
