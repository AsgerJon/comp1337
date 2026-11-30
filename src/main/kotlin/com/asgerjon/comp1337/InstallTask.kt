package com.asgerjon.comp1337

import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task

/**
 * IDE glue: runs the managed-mode download as a cancellable background
 * task with a progress bar, then starts the server. The work itself is
 * [ManagedRuntime.install].
 */
class InstallTask(
  private val service: LocalModelService,
  private val config: CompletionConfig,
) : Task.Backgroundable(null, "Downloading comp1337 model", true) {
  override fun run(indicator: ProgressIndicator) {
    indicator.isIndeterminate = false
    service.runtime.install(config) { done, total ->
      indicator.checkCanceled()
      indicator.fraction = done.toDouble() / total
      val progress = "${done / MB} / ${total / MB} MB"
      indicator.text2 = progress
      service.status.show(StatusKind.DOWNLOADING, progress)
    }
  }

  override fun onSuccess() {
    service.show(
      Notice("Managed model installed; starting llama-server.", false, null)
    )
    service.warmupInBackground()
  }

  override fun onCancel() {
    service.status.show(StatusKind.NEEDS_DOWNLOAD, "Download cancelled")
  }

  override fun onThrowable(error: Throwable) {
    service.status.show(StatusKind.ERROR, "Download failed: $error")
    if (error !is Comp1337Exception) {
      super.onThrowable(error)
      return
    }
    service.show(Notice(error.reason, true, error.fix))
  }

  private companion object {
    const val MB = 1_000_000L
  }
}
