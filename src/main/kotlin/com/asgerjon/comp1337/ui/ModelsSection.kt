package com.asgerjon.comp1337.ui

import com.asgerjon.comp1337.ByteSize
import com.asgerjon.comp1337.Comp1337Exception
import com.asgerjon.comp1337.Comp1337Settings
import com.asgerjon.comp1337.DownloadState
import com.asgerjon.comp1337.DownloadStatus
import com.asgerjon.comp1337.LocalModelService
import com.asgerjon.comp1337.ManagedModel
import com.asgerjon.comp1337.ServerBuild
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.util.text.StringUtil
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Panel
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.GridBagConstraints
import java.awt.GridBagLayout
import javax.swing.ButtonGroup
import javax.swing.JButton
import javax.swing.JEditorPane
import javax.swing.JPanel

/**
 * IDE glue: the top of the settings page. One line per managed model
 * with its download state, where it is saved, and a button to download
 * or remove it; the radio buttons pick the model to run. Greyed out
 * while [external] says the user runs their own server.
 */
class ModelsSection(
  private val service: LocalModelService,
  private val settings: Comp1337Settings.State,
  private val external: () -> Boolean,
) {
  private val lines = ManagedModel.entries.map { ModelLine(it, service) }
  private val group = ButtonGroup()
  private val grid = JPanel(GridBagLayout())
  private val gpu =
    JBCheckBox("Use the graphics card (Vulkan, or Metal on macOS)")
  private lateinit var note: JEditorPane
  private lateinit var server: JEditorPane
  private lateinit var removeAll: JButton

  // True from the click on Remove all until the files are gone.
  private var removing = false

  init {
    var y = 0
    for (line in lines) {
      group.add(line.radio)
      val state = JPanel(BorderLayout())
      state.isOpaque = false
      state.add(line.state, BorderLayout.CENTER)
      state.add(line.bar, BorderLayout.SOUTH)
      val where = JPanel(BorderLayout(JBUI.scale(GAP), 0))
      where.isOpaque = false
      where.add(line.path, BorderLayout.CENTER)
      where.add(line.open, BorderLayout.EAST)
      grid.add(line.radio, at(0, y, 0.0, 1, GAP, 0))
      grid.add(line.hint, at(1, y, 1.0, 1, GAP, 0))
      grid.add(state, at(2, y, 0.0, 1, GAP, 0))
      grid.add(line.action, at(3, y, 0.0, 1, GAP, 0))
      grid.add(where, at(0, y + 1, 1.0, COLUMNS, 0, INDENT))
      y += 2
    }
  }

  private fun at(
    x: Int,
    y: Int,
    weight: Double,
    width: Int,
    top: Int,
    left: Int,
  ): GridBagConstraints {
    val c = GridBagConstraints()
    c.gridx = x
    c.gridy = y
    c.weightx = weight
    c.gridwidth = width
    c.fill = GridBagConstraints.HORIZONTAL
    c.anchor = GridBagConstraints.WEST
    c.insets = JBUI.insets(top, left, 0, GAP)
    return c
  }

  /** Adds the section to [panel]. */
  fun build(panel: Panel) {
    panel.group("Models") {
      row { note = comment("").component }
      row {
        cell(grid)
          .align(AlignX.FILL)
          .onIsModified { changed() }
          .onApply { picked()?.let { settings.managedModel = it.id } }
          .onReset { pick(settings.managedModel) }
      }
      row {
        cell(gpu).bindSelected(settings::useGpu)
      }
      row {
        server = comment("").resizableColumn().component
        removeAll = button("Remove All Downloads...") {
          removeAll()
        }.component
      }
    }
  }

  /** The model whose radio button is selected, applied or not. */
  fun picked(): ManagedModel? =
    lines.firstOrNull { it.radio.isSelected }?.model

  private fun changed(): Boolean {
    val model = picked() ?: return false
    return model.id != settings.managedModel
  }

  private fun pick(id: String) {
    group.clearSelection()
    for (line in lines) {
      if (line.model.id == id) line.radio.isSelected = true
    }
  }

  /** Shows the state of every model and of llama-server. */
  fun refresh() {
    val usable = !external()
    val busy = service.runtime.downloading() != null
    val running = if (service.paused()) null else service.selected()
    var anything = false
    for (line in lines) {
      val inUse = usable && line.model == running
      val state = line.refresh(usable, busy, inUse)
      if (state == DownloadState.INSTALLED) anything = true
    }
    gpu.isEnabled = usable
    set(
      note,
      if (usable) {
        "comp1337 downloads these and runs them on this machine. " +
          "Pick the one to use. A model you have downloaded stays " +
          "until you remove it."
      } else {
        "<b>Not used in external mode</b>: comp1337 talks to the " +
          "external server. See External Server below."
      },
    )
    val program = try {
      service.runtime.server()
    } catch (e: Comp1337Exception) {
      // This machine has no llama-server build; the reason says so.
      set(server, StringUtil.escapeXmlEntities(e.reason))
      removeAll.isEnabled = usable && !busy && !removing && anything
      return
    }
    val here = program.state == DownloadState.INSTALLED
    set(server, StringUtil.escapeXmlEntities(serverNote(program)))
    removeAll.isEnabled =
      usable && !busy && !removing && (anything || here)
  }

  private fun serverNote(program: DownloadStatus): String {
    val name = "llama-server ${ServerBuild.RELEASE}, the program that " +
      "runs the models"
    val size = ByteSize.text(program.totalBytes)
    if (program.state == DownloadState.INSTALLED) {
      return "$name: downloaded ($size)."
    }
    return "$name: not downloaded ($size). It comes with the first model."
  }

  private fun set(pane: JEditorPane, text: String) {
    if (pane.getClientProperty(SHOWN) == text) return
    pane.putClientProperty(SHOWN, text)
    pane.text = text
  }

  private fun removeAll() {
    val size = ByteSize.text(service.runtime.downloadedBytes())
    val sure = Ask.sure(
      "Are you sure you want to stop llama-server and remove it and " +
        "every downloaded model ($size)? You can download them again " +
        "later. Your history is not touched.",
      "Remove All Downloads",
      "Remove",
    )
    if (!sure) return
    removing = true
    service.deleteDownloads { problem ->
      removing = false
      if (problem != null) {
        Messages.showErrorDialog(removeAll, problem, "comp1337")
      }
    }
  }

  private companion object {
    const val GAP = 8
    const val INDENT = 24
    const val COLUMNS = 4
    const val SHOWN = "comp1337.shown"
  }
}
