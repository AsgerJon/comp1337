package com.asgerjon.comp1337

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.service
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.util.Consumer
import java.awt.event.MouseEvent

/**
 * IDE glue: the "comp1337 ●" smoke signal in the status bar. Shows the
 * [StatusBoard] of [LocalModelService]; a click opens the settings.
 */
class Comp1337StatusWidget(private val project: Project) :
  StatusBarWidget, StatusBarWidget.TextPresentation {
  private val board = service<LocalModelService>().status
  private var subscription: AutoCloseable? = null

  override fun ID(): String = ID

  override fun getPresentation(): StatusBarWidget.WidgetPresentation = this

  override fun install(statusBar: StatusBar) {
    subscription = board.listen {
      ApplicationManager.getApplication().invokeLater {
        statusBar.updateWidget(ID)
      }
    }
  }

  override fun getText(): String = board.current().text

  override fun getTooltipText(): String = board.current().tooltip

  override fun getAlignment(): Float = 0f

  override fun getClickConsumer(): Consumer<MouseEvent> = Consumer {
    ShowSettingsUtil.getInstance()
      .showSettingsDialog(project, Comp1337Configurable::class.java)
  }

  override fun dispose() {
    subscription?.close()
    subscription = null
  }

  companion object {
    const val ID: String = "comp1337.status"
  }
}
