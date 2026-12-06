package com.asgerjon.comp1337

import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task

/**
 * IDE glue: downloads llama-server and [model] as a cancellable
 * background task with a progress bar, then starts the model if it is
 * the selected one. The work itself is [ManagedRuntime.install].
 *
 * Everything happens in [run]: the platform delivers a background
 * task's callbacks only once no dialog is open, and downloads are
 * mostly started from the settings dialog. The status only follows a
 * download of the selected model; any other model is running fine
 * meanwhile.
 */
class InstallTask(
  private val service: LocalModelService,
  private val model: ManagedModel,
) : Task.Backgroundable(null, "Downloading ${model.title}", true) {
  override fun run(indicator: ProgressIndicator) {
    indicator.isIndeterminate = false
    service.installing(indicator)
    try {
      service.runtime.install(model) { done, total ->
        indicator.checkCanceled()
        indicator.fraction = done.toDouble() / total
        val progress = ByteSize.progress(done, total)
        indicator.text2 = progress
        report(StatusKind.DOWNLOADING, "${model.title}: $progress")
      }
    } catch (e: ProcessCanceledException) {
      report(StatusKind.NEEDS_DOWNLOAD, "Download cancelled")
      throw e
    } catch (e: Comp1337Exception) {
      report(StatusKind.ERROR, "Download failed: ${e.reason}")
      service.show(Notice(e.reason, true, e.fix))
      return
    } finally {
      service.installing(null)
    }
    service.show(Notice("${model.title} is downloaded.", false, null))
    if (model == service.selected()) service.retry()
  }

  private fun report(kind: StatusKind, detail: String) {
    if (model == service.selected()) service.status.show(kind, detail)
  }
}
