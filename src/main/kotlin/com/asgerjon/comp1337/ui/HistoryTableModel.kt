package com.asgerjon.comp1337.ui

import com.asgerjon.comp1337.FeedbackEntry
import com.asgerjon.comp1337.HistoryView
import java.time.ZoneId
import javax.swing.table.AbstractTableModel

/**
 * IDE glue: the history as a table, newest first. The wording of each
 * cell is [HistoryView]'s.
 */
class HistoryTableModel : AbstractTableModel() {
  private var entries: List<FeedbackEntry> = listOf()
  private val zone = ZoneId.systemDefault()

  /** Shows [newestFirst] in place of what was there. */
  fun show(newestFirst: List<FeedbackEntry>) {
    entries = newestFirst
    fireTableDataChanged()
  }

  /** The entry in table row [row]. */
  fun entry(row: Int): FeedbackEntry = entries[row]

  override fun getRowCount(): Int = entries.size

  override fun getColumnCount(): Int = COLUMNS.size

  override fun getColumnName(column: Int): String = COLUMNS[column]

  override fun getValueAt(row: Int, column: Int): Any {
    val entry = entries[row]
    return when (column) {
      0 -> HistoryView.time(entry.time, zone)
      1 -> entry.file
      2 -> entry.label.shown
      else -> HistoryView.summary(entry.suggestion)
    }
  }

  private companion object {
    val COLUMNS =
      listOf("When", "File", "Result", "Accepted suggestion")
  }
}
