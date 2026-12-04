package com.asgerjon.comp1337.ui

import com.asgerjon.comp1337.ByteSize
import com.asgerjon.comp1337.DownloadState
import com.asgerjon.comp1337.LocalModelService
import com.asgerjon.comp1337.ManagedModel
import com.intellij.ide.actions.RevealFileAction
import com.intellij.openapi.ui.Messages
import com.intellij.ui.components.ActionLink
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBRadioButton
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import javax.swing.JButton
import javax.swing.JProgressBar

/**
 * IDE glue: the controls of one model on the settings page. What they
 * show comes from [com.asgerjon.comp1337.ManagedRuntime.status].
 */
class ModelLine(
  val model: ManagedModel,
  private val service: LocalModelService,
) {
  val radio = JBRadioButton(model.title)
  val hint = JBLabel("${model.size}, ${model.hint}")
  val state = JBLabel()
  val bar = JProgressBar(0, BAR_STEPS)
  val action = JButton("Download")

  // A text field dressed as a label: the path can be selected and
  // copied, and a long one does not make the page wider.
  val path = JBTextField()
  val open = ActionLink("Open folder") {
    RevealFileAction.openFile(service.runtime.status(model).path)
  }

  private var shown = DownloadState.MISSING

  // True from the click on Remove until the file is gone.
  private var removing = false

  init {
    hint.foreground = UIUtil.getContextHelpForeground()
    path.foreground = UIUtil.getContextHelpForeground()
    path.isEditable = false
    path.isOpaque = false
    path.border = JBUI.Borders.empty()
    path.font = JBFont.small()
    path.columns = PATH_COLUMNS
    action.addActionListener { act() }
  }

  /**
   * Shows the model's state. [usable] is false in external mode, where
   * everything is greyed out; [busy] is true while any download runs,
   * and then nothing else can be downloaded or removed; [inUse] marks
   * the model that is running. Returns the state it shows.
   */
  fun refresh(
    usable: Boolean,
    busy: Boolean,
    inUse: Boolean,
  ): DownloadState {
    val status = service.runtime.status(model)
    shown = status.state
    val told = when (status.state) {
      DownloadState.MISSING -> status.state.shown
      DownloadState.INSTALLED ->
        if (inUse) "${status.state.shown}, in use" else status.state.shown
      DownloadState.DOWNLOADING ->
        ByteSize.progress(status.doneBytes, status.totalBytes)
    }
    val downloading = status.state == DownloadState.DOWNLOADING
    val installed = status.state == DownloadState.INSTALLED
    state.text = told
    bar.isVisible = downloading
    if (downloading && status.totalBytes > 0) {
      bar.value = (status.doneBytes * BAR_STEPS / status.totalBytes).toInt()
    }
    action.text = when (status.state) {
      DownloadState.MISSING -> "Download"
      DownloadState.DOWNLOADING -> "Cancel"
      DownloadState.INSTALLED -> "Remove..."
    }
    action.isEnabled = usable && !removing && (downloading || !busy)
    val where = status.path.toString()
    val words = if (installed) where else "Will be saved to $where"
    if (path.text != words) {
      path.text = words
      path.caretPosition = 0
    }
    open.isVisible = installed
    // The path stays enabled: it is grey already, and a disabled text
    // field would stand out instead.
    for (part in listOf(radio, hint, state, open)) {
      part.isEnabled = usable
    }
    return status.state
  }

  private fun act() {
    when (shown) {
      DownloadState.MISSING -> service.install(model)
      DownloadState.DOWNLOADING -> service.cancelInstall()
      DownloadState.INSTALLED -> remove()
    }
  }

  private fun remove() {
    val sure = Ask.sure(
      "Are you sure you want to remove ${model.title} (${model.size}) " +
        "from this machine? You can download it again later.",
      "Remove ${model.title}",
      "Remove",
    )
    if (!sure) return
    removing = true
    service.remove(model) { problem ->
      removing = false
      if (problem != null) {
        Messages.showErrorDialog(action, problem, "comp1337")
      }
    }
  }

  private companion object {
    const val BAR_STEPS = 1000
    const val PATH_COLUMNS = 20
  }
}
