package com.asgerjon.comp1337

import com.intellij.openapi.application.readAction
import com.intellij.openapi.components.service
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity

/**
 * IDE glue: warms the model once per IDE session, not per project, with
 * the window around the caret of the editor that is open, if any.
 */
class WarmupStartupActivity : ProjectActivity {
  override suspend fun execute(project: Project) {
    val settings = service<Comp1337Settings>().state
    service<LocalModelService>().engine.warmup(settings) { config ->
      readAction {
        val editors = FileEditorManager.getInstance(project)
        val editor = editors.selectedTextEditor
        if (editor == null) {
          null
        } else {
          CaretWindow.around(
            editor.document.charsSequence,
            editor.caretModel.offset,
            config,
          )
        }
      }
    }
  }
}
