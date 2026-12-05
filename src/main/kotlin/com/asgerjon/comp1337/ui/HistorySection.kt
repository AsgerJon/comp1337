package com.asgerjon.comp1337.ui

import com.asgerjon.comp1337.Comp1337Exception
import com.asgerjon.comp1337.Comp1337Settings
import com.asgerjon.comp1337.FeedbackEntry
import com.asgerjon.comp1337.FeedbackLabel
import com.asgerjon.comp1337.HistoryView
import com.asgerjon.comp1337.LocalModelService
import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptor
import com.intellij.openapi.fileChooser.FileChooserFactory
import com.intellij.openapi.fileChooser.FileSaverDescriptor
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.DoubleClickListener
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Panel
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.layout.selected
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.JBUI
import java.awt.event.MouseEvent
import java.nio.file.Path
import javax.swing.JButton
import javax.swing.JEditorPane

/**
 * IDE glue: the history part of the settings page. It explains how the
 * history teaches comp1337, says how much there is, lists it, and lets
 * the user look at, edit, delete, import and export it. The work is
 * [com.asgerjon.comp1337.FeedbackLog]'s.
 */
class HistorySection(
  private val service: LocalModelService,
  private val settings: Comp1337Settings.State,
) {
  private val rows = HistoryTableModel()
  private val table = JBTable(rows)
  private lateinit var stats: JEditorPane
  private lateinit var edit: JButton
  private lateinit var delete: JButton
  private lateinit var export: JButton
  private lateinit var deleteAll: JButton

  /** Adds the section to [panel]. */
  fun build(panel: Panel) {
    table.setShowGrid(false)
    table.emptyText.text =
      "No history yet. Accept a suggestion and it shows up here."
    table.selectionModel.addListSelectionListener { enable() }
    for ((column, width) in WIDTHS.withIndex()) {
      table.columnModel.getColumn(column).preferredWidth = JBUI.scale(width)
    }
    val open = object : DoubleClickListener() {
      override fun onDoubleClick(event: MouseEvent): Boolean {
        edit()
        return true
      }
    }
    open.installOn(table)
    val scroll = JBScrollPane(table)
    scroll.preferredSize = JBUI.size(WIDTH, HEIGHT)
    panel.group("Your History") {
      row {
        text(
          "comp1337 learns from what you keep. Each time you accept " +
            "a suggestion, the first line of what you took is " +
            "recorded. Leave that line untouched for the keep time " +
            "and it is <b>kept</b>. Your newest kept lines go in " +
            "front of every request, so the model sees how you " +
            "write. A line you take back with Undo is recorded as " +
            "<b>undone</b> and is never shown to the model."
        )
      }
      row {
        comment(
          "Only suggestions are recorded, never what you type. Your " +
            "history stays on this machine unless you export it. To " +
            "teach it yourself: delete what you do not want copied, " +
            "edit an entry into what you would have written, or " +
            "import a history from another machine."
        )
      }
      row { stats = text("").component }
      row { cell(scroll).align(AlignX.FILL) }
      row {
        edit = button("View and Edit...") { edit() }.component
        delete = button("Delete...") { delete() }.component
        button("Import...") { import() }
        export = button("Export...") { export() }.component
        deleteAll = button("Delete All...") { deleteAll() }.component
      }
      lateinit var record: JBCheckBox
      row {
        record = checkBox("Record the suggestions I accept")
          .bindSelected(settings::recordFeedback)
          .component
        checkBox("Show the model what I kept")
          .bindSelected(settings::useHistory)
      }
      indent {
        row {
          checkBox("Also record words I take one at a time")
            .bindSelected(settings::recordWords)
            .enabledIf(record.selected)
            .comment(
              "Off: the word key adds nothing to your history, only " +
                "Tab and the line key do. On: the words you take on " +
                "one line are one entry."
            )
        }
      }
    }
    reload()
  }

  /**
   * Shows the history again if it grew or shrank meanwhile: a suggestion
   * accepted just before the page was opened is recorded while it is
   * open.
   */
  fun refresh() {
    val count = try {
      service.feedback.entries().size
    } catch (e: Comp1337Exception) {
      return
    }
    if (count != rows.rowCount) reload()
  }

  /** Reads the history again and shows it. */
  private fun reload() {
    val log = service.feedback
    val entries = try {
      log.entries()
    } catch (e: Comp1337Exception) {
      rows.show(listOf())
      stats.text = StringUtil.escapeXmlEntities(e.reason)
      enable()
      return
    }
    rows.show(entries.asReversed())
    val kept = log.count(FeedbackLabel.ACCEPTED)
    val undone = log.count(FeedbackLabel.UNDONE)
    val shown = service.shownToModel()
    val model = when {
      shown == null -> ""
      shown == 0 -> ". The model is shown none of it right now."
      else -> ". The model is shown the newest <b>$shown</b> kept."
    }
    stats.text = HistoryView.stats(kept, undone, log.bytes()) + model
    enable()
  }

  private fun enable() {
    val selected = table.selectedRowCount
    edit.isEnabled = selected == 1
    delete.isEnabled = selected > 0
    export.isEnabled = rows.rowCount > 0
    deleteAll.isEnabled = true
  }

  private fun selected(): List<FeedbackEntry> =
    table.selectedRows.map { rows.entry(table.convertRowIndexToModel(it)) }

  /** Runs [work], shows why it failed if it did, and reloads. */
  private fun change(work: () -> Unit) {
    try {
      work()
    } catch (e: Comp1337Exception) {
      Messages.showErrorDialog(table, e.reason, "comp1337")
    }
    reload()
  }

  private fun edit() {
    val entry = selected().singleOrNull() ?: return
    val dialog = HistoryEntryDialog(table, entry)
    if (!dialog.showAndGet()) return
    change {
      service.feedback.replace(
        entry,
        dialog.label,
        dialog.textBefore,
        dialog.textSuggestion,
        dialog.textAfter,
      )
    }
  }

  private fun delete() {
    val gone = selected()
    val what = if (gone.size == 1) "this entry" else "${gone.size} entries"
    val question = "Are you sure you want to delete $what from your " +
      "history? This cannot be undone."
    if (!Ask.sure(question, "Delete From History", "Delete")) return
    change { service.feedback.remove(gone) }
  }

  private fun deleteAll() {
    val question = "Are you sure you want to delete your whole " +
      "history? This cannot be undone. Export it first if you may " +
      "want it back."
    if (!Ask.sure(question, "Delete All History", "Delete")) return
    change { service.feedback.forget() }
  }

  private fun import() {
    val descriptor =
      FileChooserDescriptor(true, false, false, false, false, false)
    descriptor.title = "Import History"
    descriptor.description =
      "A history file that comp1337 exported (JSON lines)"
    val file = FileChooser.chooseFile(descriptor, table, null, null)
      ?: return
    change {
      val added = service.feedback.importFrom(Path.of(file.path))
      Messages.showInfoMessage(
        table,
        "Added $added entries to your history. Entries you already " +
          "had were skipped.",
        "comp1337",
      )
    }
  }

  private fun export() {
    val descriptor = FileSaverDescriptor(
      "Export History",
      "Saves your whole history as one file (JSON lines)",
      "jsonl",
    )
    val dialog = FileChooserFactory.getInstance()
      .createSaveFileDialog(descriptor, table)
    val home: Path? = null
    val target = dialog.save(home, "comp1337-history.jsonl") ?: return
    change {
      val count = service.feedback.exportTo(target.file.toPath())
      Messages.showInfoMessage(
        table,
        "Wrote $count entries to ${target.file}.",
        "comp1337",
      )
    }
  }

  private companion object {
    const val WIDTH = 560
    const val HEIGHT = 170

    /** Column widths: when, file, result, and the suggestion wide. */
    val WIDTHS = listOf(130, 150, 60, 420)
  }
}
