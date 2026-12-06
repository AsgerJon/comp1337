package com.asgerjon.comp1337.ui

import com.asgerjon.comp1337.FeedbackEntry
import com.asgerjon.comp1337.FeedbackLabel
import com.asgerjon.comp1337.HistoryView
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.editor.colors.EditorFontType
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.dsl.builder.Align
import com.intellij.ui.dsl.builder.panel
import java.awt.Component
import java.time.ZoneId
import javax.swing.JComponent

/**
 * IDE glue: shows one record in full, its context, the accepted
 * suggestion and the code after it, and lets the user change all three
 * and whether the record counts as kept. The caller saves.
 */
class HistoryEntryDialog(
  parent: Component,
  private val entry: FeedbackEntry,
) : DialogWrapper(parent, true) {
  private val before = area(entry.before, SIDE_ROWS)
  private val suggestion = area(entry.suggestion, MAIN_ROWS)
  private val after = area(entry.after, SIDE_ROWS)
  private val kept = JBCheckBox(
    "Kept: the model may be shown this record as an example",
    entry.label == FeedbackLabel.ACCEPTED,
  )

  init {
    title = "History Record"
    setOKButtonText("Save")
    init()
  }

  /** Whether the entry is to count as kept or as undone. */
  val label: FeedbackLabel
    get() = if (kept.isSelected) {
      FeedbackLabel.ACCEPTED
    } else {
      FeedbackLabel.UNDONE
    }

  val textBefore: String get() = before.text
  val textSuggestion: String get() = suggestion.text
  val textAfter: String get() = after.text

  override fun createCenterPanel(): JComponent = panel {
    row {
      val time = HistoryView.time(entry.time, ZoneId.systemDefault())
      comment("$time, in ${entry.file}, from ${entry.model}")
    }
    row { label("Context, the code before the suggestion:") }
    row { scrollCell(before).align(Align.FILL) }.resizableRow()
    row { label("Accepted suggestion:") }
    row { scrollCell(suggestion).align(Align.FILL) }.resizableRow()
    row { label("Code after the suggestion:") }
    row { scrollCell(after).align(Align.FILL) }.resizableRow()
    row { cell(kept) }
  }

  private fun area(text: String, rows: Int): JBTextArea {
    val area = JBTextArea(text, rows, COLUMNS)
    area.font = EditorColorsManager.getInstance().globalScheme
      .getFont(EditorFontType.PLAIN)
    return area
  }

  private companion object {
    const val COLUMNS = 80
    const val SIDE_ROWS = 6
    const val MAIN_ROWS = 8
  }
}
