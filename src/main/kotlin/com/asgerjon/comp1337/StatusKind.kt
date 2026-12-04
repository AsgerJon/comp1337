package com.asgerjon.comp1337

/**
 * What comp1337 is doing: the [symbol] and [label] for the status bar,
 * and the [headline] the settings page shows in large type.
 */
enum class StatusKind(
  val symbol: String,
  val label: String,
  val headline: String,
) {
  PAUSED("○", "paused", "Paused"),
  NEEDS_DOWNLOAD("↓", "needs download", "Waiting for a download"),
  DOWNLOADING("↓", "downloading", "Downloading"),
  STARTING("…", "starting", "Starting"),
  READY("●", "ready", "Running"),
  THINKING("…", "thinking", "Running"),
  SLOW("⚠", "slow", "Running slowly"),
  ERROR("⚠", "error", "Problem"),
}
