package com.asgerjon.comp1337

import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.ex.ActionUtil
import com.intellij.openapi.project.DumbAwareAction

/**
 * IDE glue: accepts the rest of the suggested line, on Ctrl+Alt+Right
 * by default. The platform has this action already, but only on the key
 * that moves the caret to the end of the line, and its class is closed;
 * so this one hands every call to the platform's, looked up by its id,
 * and exists to carry a key of its own. Like the platform's, it is only
 * enabled while a suggestion is showing; otherwise the key does what it
 * always did.
 */
class AcceptLineAction : DumbAwareAction() {
  private fun platform(): AnAction? =
    ActionManager.getInstance().getAction(PLATFORM_ID)

  override fun getActionUpdateThread(): ActionUpdateThread =
    platform()?.actionUpdateThread ?: ActionUpdateThread.BGT

  override fun update(e: AnActionEvent) {
    val action = platform()
    if (action == null) {
      e.presentation.isEnabled = false
      return
    }
    ActionUtil.updateAction(action, e)
  }

  override fun actionPerformed(e: AnActionEvent) {
    val action = platform() ?: return
    ActionUtil.performAction(action, e)
  }

  private companion object {
    const val PLATFORM_ID = "InsertInlineCompletionLineAction"
  }
}
