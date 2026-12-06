package com.asgerjon.comp1337

/** Whether a managed download is on this machine. */
enum class DownloadState(val shown: String) {
  MISSING("Not downloaded"),
  DOWNLOADING("Downloading"),
  INSTALLED("Downloaded"),
}
