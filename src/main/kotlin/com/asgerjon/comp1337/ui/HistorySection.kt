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
 * IDE glue: the history in the Fine Tuning part of the settings page.
 * It explains how the records of accepted suggestions teach comp1337,
 * says how many there are, lists them, and lets the user look at,
 * edit, delete, import and export them. The work is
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

  /**
   * Adds the history to [panel], which is the Fine Tuning part of the
   * page.
   */
  fun build(panel: Panel) {
    table.setShowGrid(false)
    table.emptyText.text =
      "No records yet. Accept a suggestion and its record shows up here."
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
    with(panel) {
      row {
        text(
          "comp1337 learns from the suggestions you accept. An " +
            "accepted suggestion leaves a <b>record</b>: its " +
            "context, which is the code in front of it, and the " +
            "first line of what was accepted. If that line is still " +
            "untouched when the keep time ends, the record is " +
            "<b>kept</b>. The newest kept records go in front of " +
            "every request, so the model sees how you write. If the " +
            "line is taken back with Undo, the record is " +
            "<b>undone</b> and is never shown to the model."
        )
      }
      row {
        comment(
          "Rejected suggestions, the ones you ignore, leave no " +
            "record, and nothing you type is ever recorded. Records " +
            "stay on this machine unless you export them. To teach " +
            "comp1337 yourself: delete records you do not want " +
            "copied, edit a record into what you would have " +
            "written, or import records from another machine."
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
        record = checkBox("Record accepted suggestions")
          .bindSelected(settings::recordFeedback)
          .component
        checkBox("Show kept records to the model")
          .bindSelected(settings::useHistory)
      }
      indent {
        row {
          checkBox(
            "Record suggestions that were accepted one word at a time"
          )
            .bindSelected(settings::recordWords)
            .enabledIf(record.selected)
            .comment(
              "Off: only suggestions accepted with Tab or a line key " +
                "leave a record. On: the words accepted on one line " +
                "leave one record together."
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
      shown == 0 -> ". The model is shown none of them right now."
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
    val what =
      if (gone.size == 1) "this record" else "these ${gone.size} records"
    val question =
      "Are you sure you want to delete $what? This cannot be undone."
    if (!Ask.sure(question, "Delete Records", "Delete")) return
    change { service.feedback.remove(gone) }
  }

  private fun deleteAll() {
    val question = "Are you sure you want to delete every record in " +
      "your history? This cannot be undone. Export them first if you " +
      "may want them back."
    if (!Ask.sure(question, "Delete All Records", "Delete")) return
    change { service.feedback.forget() }
  }

  private fun import() {
    val descriptor =
      FileChooserDescriptor(true, false, false, false, false, false)
    descriptor.title = "Import Records"
    descriptor.description =
      "A file of records that comp1337 exported (JSON lines)"
    val file = FileChooser.chooseFile(descriptor, table, null, null)
      ?: return
    change {
      val added = service.feedback.importFrom(Path.of(file.path))
      Messages.showInfoMessage(
        table,
        "Added $added records to your history. Records that were " +
          "already in it were skipped.",
        "comp1337",
      )
    }
  }

  private fun export() {
    val descriptor = FileSaverDescriptor(
      "Export Records",
      "Saves every record, kept and undone, as one file (JSON lines)",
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
        "Wrote $count records to ${target.file}.",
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
