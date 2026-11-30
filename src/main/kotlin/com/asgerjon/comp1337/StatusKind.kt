package com.asgerjon.comp1337

/** What comp1337 is doing, with the symbol shown in the status bar. */
enum class StatusKind(val symbol: String, val label: String) {
  OFF("○", "off"),
  NEEDS_DOWNLOAD("↓", "needs download"),
  DOWNLOADING("↓", "downloading"),
  STARTING("…", "starting llama-server"),
  READY("●", "ready"),
  THINKING("…", "thinking"),
  SLOW("⚠", "slow"),
  ERROR("⚠", "error"),
}
