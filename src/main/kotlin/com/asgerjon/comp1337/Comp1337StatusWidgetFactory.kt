package com.asgerjon.comp1337

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.StatusBarWidget
import com.intellij.openapi.wm.StatusBarWidgetFactory

/** IDE glue: registers [Comp1337StatusWidget] in every status bar. */
class Comp1337StatusWidgetFactory : StatusBarWidgetFactory {
  override fun getId(): String = Comp1337StatusWidget.ID

  override fun getDisplayName(): String = "comp1337"

  override fun createWidget(project: Project): StatusBarWidget =
    Comp1337StatusWidget(project)
}
