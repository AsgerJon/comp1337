package com.asgerjon.comp1337.ui

import com.asgerjon.comp1337.ByteSize
import com.asgerjon.comp1337.Comp1337Exception
import com.asgerjon.comp1337.Comp1337Settings
import com.asgerjon.comp1337.LocalModelService
import com.asgerjon.comp1337.PauseNote
import com.asgerjon.comp1337.ServerMode
import com.asgerjon.comp1337.Status
import com.asgerjon.comp1337.StatusKind
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.keymap.KeymapUtil
import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.AnimatedIcon
import com.intellij.ui.JBColor
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Panel
import com.intellij.ui.dsl.builder.RightGap
import com.intellij.ui.dsl.builder.TopGap
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.UIUtil
import java.awt.Color
import javax.swing.Icon
import javax.swing.JButton
import javax.swing.JEditorPane
import javax.swing.JLabel

/**
 * IDE glue: the status block of the settings page. In large type what
 * comp1337 is doing right now, the reason under it, a button to pause
 * or resume, and the field to try it in. What it shows is the
 * [com.asgerjon.comp1337.StatusBoard].
 */
class StatusSection(
  private val service: LocalModelService,
  private val settings: Comp1337Settings.State,
) {
  private val field = TryField(service)
  private val spinner = AnimatedIcon.Default()
  private lateinit var icon: JLabel
  private lateinit var headline: JLabel
  private lateinit var detail: JEditorPane
  private lateinit var download: JButton
  private lateinit var retry: JButton
  private lateinit var pause: JButton
  private var shown = ""

  /** Adds the section to [panel]. */
  fun build(panel: Panel) {
    panel.group("Status") {
      row {
        icon = icon(AllIcons.General.InspectionsOK)
          .gap(RightGap.SMALL)
          .component
        headline = label("")
          .resizableColumn()
          .applyToComponent { font = JBFont.h2().asBold() }
          .component
        download = button("Download") {
          service.selected()?.let { service.install(it) }
        }.component
        retry = button("Try Again") { service.retry() }.component
        pause = button("Pause") { toggle() }.component
      }
      row { detail = text("").component }
      // In the colour and size of ordinary text, with the keys in
      // bold: as a small grey comment it was hard to read.
      row {
        text(
          "<b>Try it:</b> type in the field below and comp1337 shows " +
            "a suggestion in grey.<br>" +
            "<b>${key(WHOLE)}</b> accepts all of it, " +
            "<b>${key(WORD)}</b> its next word and " +
            "<b>${key(LINE)}</b> the rest of its line."
        )
      }.topGap(TopGap.SMALL)
      row { cell(field.component).align(AlignX.FILL) }
        .topGap(TopGap.SMALL)
      row { comment("Nothing typed or accepted here leaves a record.") }
    }
  }

  /** The key of [actionId] as the keymap has it, such as Ctrl+Right. */
  private fun key(actionId: String): String {
    // As in TryField: the keymap knows the keys once actions are loaded.
    ActionManager.getInstance()
    return KeymapUtil.getFirstKeyboardShortcutText(actionId)
      .ifEmpty { "No key" }
  }

  private fun toggle() {
    if (service.paused()) service.resume() else service.pause()
    refresh()
  }

  /** Shows the status as it is now. */
  fun refresh() {
    val status = service.status.current()
    val kind = status.kind
    icon.icon = icon(kind)
    headline.text = kind.headline
    headline.foreground = color(kind)
    val words = StringUtil.escapeXmlEntities(detail(status))
    if (words != shown) {
      shown = words
      detail.text = words
    }
    pause.text = if (kind == StatusKind.PAUSED) "Resume" else "Pause"
    retry.isVisible = kind == StatusKind.ERROR
    val pending = pending()
    download.isVisible = kind == StatusKind.NEEDS_DOWNLOAD && pending > 0
    download.text = "Download ${ByteSize.text(pending)}"
  }

  /** Stops the try field's request, if one is running. */
  fun close() {
    field.close()
  }

  private fun detail(status: Status): String {
    val model = service.selected()
    if (status.kind != StatusKind.PAUSED || model == null) {
      return status.detail
    }
    val mode = if (settings.mode == ServerMode.EXTERNAL.id) {
      ServerMode.EXTERNAL
    } else {
      ServerMode.MANAGED
    }
    return PauseNote.of(mode, model, service.runtime.status(model).state)
  }

  /** Bytes the selected model still needs, 0 if that cannot be said. */
  private fun pending(): Long {
    val model = service.selected() ?: return 0
    if (service.runtime.downloading() != null) return 0
    return try {
      service.runtime.pendingBytes(model)
    } catch (e: Comp1337Exception) {
      0
    }
  }

  /** Green for running, blue for on its way, amber and red for not. */
  private fun color(kind: StatusKind): Color = when (kind) {
    StatusKind.PAUSED -> UIUtil.getLabelForeground()
    StatusKind.NEEDS_DOWNLOAD -> AMBER
    StatusKind.DOWNLOADING -> BLUE
    StatusKind.STARTING -> BLUE
    StatusKind.READY -> GREEN
    StatusKind.THINKING -> GREEN
    StatusKind.SLOW -> AMBER
    StatusKind.ERROR -> RED
  }

  private fun icon(kind: StatusKind): Icon = when (kind) {
    StatusKind.PAUSED -> AllIcons.Actions.Pause
    StatusKind.NEEDS_DOWNLOAD -> AllIcons.General.Warning
    StatusKind.DOWNLOADING -> AllIcons.Actions.Download
    StatusKind.STARTING -> spinner
    StatusKind.READY -> AllIcons.General.InspectionsOK
    StatusKind.THINKING -> AllIcons.General.InspectionsOK
    StatusKind.SLOW -> AllIcons.General.Warning
    StatusKind.ERROR -> AllIcons.General.Error
  }

  private companion object {
    // Light theme colour first, dark theme colour second.
    val GREEN = JBColor(0x1F7A36, 0x7CC982)
    val BLUE = JBColor(0x2F65D8, 0x8FB4FF)
    val AMBER = JBColor(0x8F6200, 0xE0A53C)
    val RED = JBColor(0xC7222D, 0xF58A8C)

    const val WHOLE = "InsertInlineCompletionAction"
    const val WORD = "InsertInlineCompletionWordAction"
    const val LINE = "comp1337.AcceptLine"
  }
}
