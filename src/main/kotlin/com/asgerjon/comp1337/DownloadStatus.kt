package com.asgerjon.comp1337

import java.nio.file.Path

/**
 * One managed download as the settings page shows it: its [state], the
 * [path] where it is or will be saved, and the bytes done of the total.
 * While downloading, the bytes count the whole download in progress,
 * which may include llama-server itself.
 */
class DownloadStatus(
  val state: DownloadState,
  val path: Path,
  val doneBytes: Long,
  val totalBytes: Long,
)
