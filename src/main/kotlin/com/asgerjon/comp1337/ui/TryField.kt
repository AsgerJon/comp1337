package com.asgerjon.comp1337.ui

import com.asgerjon.comp1337.AcceptLineAction
import com.asgerjon.comp1337.LocalModelService
import com.asgerjon.comp1337.SuggestionParts
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CompositeShortcutSet
import com.intellij.openapi.actionSystem.ShortcutSet
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.Inlay
import com.intellij.openapi.editor.event.CaretEvent
import com.intellij.openapi.editor.event.CaretListener
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.keymap.KeymapUtil
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.util.Disposer
import com.intellij.ui.EditorTextField
import com.intellij.util.ui.JBUI
import kotlinx.coroutines.Job
import java.awt.BorderLayout
import java.awt.Dimension
import javax.swing.JComponent
import javax.swing.JPanel

/**
 * IDE glue: an editor on the settings page where the user types and
 * sees what comp1337 suggests, in grey at the caret. The keys that
 * accept a suggestion in a real editor, whole, by the word or by the
 * line, do the same here. It asks [LocalModelService.trySuggest], so
 * nothing typed here is recorded.
 *
 * It shows [LINES] lines with their numbers, and it is set apart from
 * the rest of the page by [HazardLook] and a [HazardBorder].
 */
class TryField(private val service: LocalModelService) {
  private val document = EditorFactory.getInstance().createDocument(SAMPLE)

  /** Python where the IDE knows it, plain text elsewhere. */
  private val type =
    FileTypeManager.getInstance().getFileTypeByExtension("py")

  private val field = EditorTextField(document, null, type, false, false)

  /** The field in its frame, to put on the page. */
  val component: JComponent = JPanel(BorderLayout())

  private val life = Disposer.newDisposable("comp1337 try field")
  private var job: Job? = null
  private var ghostAt = 0
  private var ghostText = ""
  private val inlays = mutableListOf<Inlay<*>>()
  private var accepting = false

  init {
    component.border = HazardBorder()
    component.add(field, BorderLayout.CENTER)
    field.setFontInheritedFromLAF(false)
    field.background = HazardLook.ASPHALT
    // A first guess; the editor's own line height follows below.
    field.preferredSize = JBUI.size(WIDTH, LINES * GUESSED_LINE)
    field.addSettingsProvider { editor ->
      editor.settings.isUseSoftWraps = true
      editor.settings.isLineNumbersShown = true
      editor.setVerticalScrollbarVisible(true)
      HazardLook.apply(editor, type)
      // The frame is the border; the text field's own would double it.
      field.border = JBUI.Borders.empty()
      field.preferredSize = Dimension(
        JBUI.scale(WIDTH),
        LINES * editor.lineHeight + JBUI.scale(SLACK),
      )
      field.revalidate()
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
    // The same keys as in a real editor, read from the keymap.
    key(shortcuts(WHOLE)) { accept() }
    key(shortcuts(WORD)) { accept(SuggestionParts.word(ghostText)) }
    key(CompositeShortcutSet(shortcuts(LINE), shortcuts(PLATFORM_LINE))) {
      accept(SuggestionParts.line(ghostText))
    }
  }

  private fun shortcuts(actionId: String): ShortcutSet {
    // The keymap learns an action's default keys when the action
    // manager loads the actions, so make sure that it has.
    ActionManager.getInstance()
    return KeymapUtil.getActiveKeymapShortcuts(actionId)
  }

  /** Makes [keys] run [work] while grey text is showing. */
  private fun key(keys: ShortcutSet, work: () -> Unit) {
    val action = object : DumbAwareAction() {
      init {
        // The settings dialog is modal; without this the key does nothing.
        isEnabledInModalContext = true
      }

      override fun actionPerformed(e: AnActionEvent) {
        work()
      }

      override fun update(e: AnActionEvent) {
        e.presentation.isEnabled = ghostText.isNotEmpty()
      }

      override fun getActionUpdateThread(): ActionUpdateThread =
        ActionUpdateThread.EDT
    }
    action.registerCustomShortcutSet(keys, field)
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
      // Only if nothing was typed since and the caret is still there:
      // an answer for a place the caret has left is not shown.
      val still = field.editor?.caretModel?.offset == caret
      if (document.modificationStamp == stamp && still) {
        show(caret, suggestion)
      }
    }
  }

  /** Shows [text] in grey at [offset]: one line there, the rest below. */
  private fun show(offset: Int, text: String) {
    val editor = field.editor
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

  /** Makes all the grey text real text. */
  private fun accept() {
    accept(ghostText.length)
  }

  /**
   * Makes the first [count] characters of the grey text real text and
   * puts the caret behind them; the rest stays grey from there.
   */
  private fun accept(count: Int) {
    val taken = ghostText.take(count)
    val rest = ghostText.drop(count)
    val offset = ghostAt
    clear()
    accepting = true
    try {
      WriteCommandAction.runWriteCommandAction(null) {
        document.insertString(offset, taken)
      }
      field.editor?.caretModel?.moveToOffset(offset + taken.length)
    } finally {
      accepting = false
    }
    show(offset + taken.length, rest)
  }

  private companion object {
    const val WIDTH = 560

    /** Lines of text the field shows without scrolling. */
    const val LINES = 12

    /** Height of a line before the editor is there to say. */
    const val GUESSED_LINE = 22

    /** Room for the editor's own margin above and below the lines. */
    const val SLACK = 8
    const val SAMPLE = "def mean(values):\n  total = sum(values)\n  "

    /** The actions whose keys the field borrows; see [AcceptLineAction]. */
    const val WHOLE = "InsertInlineCompletionAction"
    const val WORD = "InsertInlineCompletionWordAction"
    const val PLATFORM_LINE = "InsertInlineCompletionLineAction"
    const val LINE = "comp1337.AcceptLine"
  }
}
