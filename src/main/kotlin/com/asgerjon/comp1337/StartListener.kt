package com.asgerjon.comp1337

import com.intellij.ide.AppLifecycleListener
import com.intellij.openapi.components.service

/**
 * IDE glue: starts [UninstallWatch] with the IDE, so that comp1337 can
 * also be uninstalled from the welcome screen, where nothing else of
 * it has run yet.
 */
class StartListener : AppLifecycleListener {
  override fun appFrameCreated(commandLineArgs: List<String>) {
    service<UninstallWatch>()
  }

  override fun welcomeScreenDisplayed() {
    service<UninstallWatch>()
  }
}
