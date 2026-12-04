package com.asgerjon.comp1337.ui

import com.asgerjon.comp1337.LocalModelService
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CustomShortcutSet
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.Inlay
import com.intellij.openapi.editor.event.CaretEvent
import com.intellij.openapi.editor.event.CaretListener
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.util.Disposer
import com.intellij.ui.EditorTextField
import com.intellij.util.ui.JBUI
import kotlinx.coroutines.Job
import java.awt.event.KeyEvent
import javax.swing.KeyStroke

/**
 * IDE glue: a small editor on the settings page where the user types
 * and sees what comp1337 suggests, in grey at the caret; Tab accepts it.
 * It asks [LocalModelService.trySuggest], so nothing typed here is
 * recorded.
 */
class TryField(private val service: LocalModelService) {
  private val document = EditorFactory.getInstance().createDocument(SAMPLE)

  /** The editor component to put on the page. */
  val component: EditorTextField = EditorTextField(
    document,
    null,
    FileTypeManager.getInstance().getFileTypeByExtension("py"),
    false,
    false,
  )

  private val life = Disposer.newDisposable("comp1337 try field")
  private var job: Job? = null
  private var ghostAt = 0
  private var ghostText = ""
  private val inlays = mutableListOf<Inlay<*>>()
  private var accepting = false

  init {
    component.setFontInheritedFromLAF(false)
    component.preferredSize = JBUI.size(WIDTH, HEIGHT)
    component.addSettingsProvider { editor ->
      editor.settings.isUseSoftWraps = true
      editor.setVerticalScrollbarVisible(true)
      editor.caretModel.addCaretListener(
        object : CaretListener {
          override fun caretPositionChanged(event: CaretEvent) {
            if (!accepting) clear()
          }
        }
      )
    }
    document.addDocumentListener(
      object : DocumentListener {
        override fun documentChanged(event: DocumentEvent) {
          if (!accepting) typed(event.offset + event.newLength)
        }
      },
      life,
    )
    val accept = object : DumbAwareAction() {
      init {
        // The settings dialog is modal; without this Tab does nothing.
        isEnabledInModalContext = true
      }

      override fun actionPerformed(e: AnActionEvent) {
        accept()
      }

      override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = ghostText.isNotEmpty()
      }

      override fun getActionUpdateThread(): ActionUpdateThread =
        ActionUpdateThread.EDT
    }
    val tab = KeyStroke.getKeyStroke(KeyEvent.VK_TAB, 0)
    accept.registerCustomShortcutSet(CustomShortcutSet(tab), component)
  }

  /** Ends the field's work when the settings page closes. */
  fun close() {
    cancel()
    Disposer.dispose(life)
  }

  /** Stops a request in flight and removes the grey text. */
  private fun cancel() {
    job?.cancel()
    clear()
  }

  /** Asks for a suggestion at [caret] for the text as it is now. */
  private fun typed(caret: Int) {
    cancel()
    val stamp = document.modificationStamp
    job = service.trySuggest(document.text, caret) { suggestion ->
      if (document.modificationStamp == stamp) show(caret, suggestion)
    }
  }

  /** Shows [text] in grey at [offset]: one line there, the rest below. */
  private fun show(offset: Int, text: String) {
    val editor = component.editor
    if (editor == null || text.isEmpty()) return
    clear()
    val lines = text.replace("\t", "    ").split('\n')
    val model = editor.inlayModel
    val first = GhostRenderer(lines.take(1))
    model.addInlineElement(offset, true, first)?.let { inlays.add(it) }
    if (lines.size > 1) {
      val rest = GhostRenderer(lines.drop(1))
      model.addBlockElement(offset, true, false, 0, rest)
        ?.let { inlays.add(it) }
    }
    ghostAt = offset
    ghostText = text
  }

  private fun clear() {
    for (inlay in inlays) Disposer.dispose(inlay)
    inlays.clear()
    ghostText = ""
  }

  /** Makes the grey text real text and puts the caret behind it. */
  private fun accept() {
    val text = ghostText
    val offset = ghostAt
    clear()
    accepting = true
    try {
      WriteCommandAction.runWriteCommandAction(null) {
        document.insertString(offset, text)
      }
      component.editor?.caretModel?.moveToOffset(offset + text.length)
    } finally {
      accepting = false
    }
  }

  private companion object {
    const val WIDTH = 560
    const val HEIGHT = 120
    const val SAMPLE = "def mean(values):\n  total = sum(values)\n  "
  }
}
