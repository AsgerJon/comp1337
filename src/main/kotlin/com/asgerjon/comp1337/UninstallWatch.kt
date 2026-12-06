package com.asgerjon.comp1337

import com.intellij.ide.plugins.IdeaPluginDescriptor
import com.intellij.ide.plugins.PluginStateListener
import com.intellij.ide.plugins.PluginStateManager
import com.intellij.openapi.Disposable
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.ui.Messages

/**
 * IDE glue: when comp1337 is uninstalled, asks whether its downloads,
 * llama-server and the models, are to be deleted as well. They stay
 * unless the user says otherwise, so that a comp1337 installed again
 * finds them. The history and the settings are never touched here.
 *
 * The IDE tells a [PluginStateListener] about every plugin that is
 * uninstalled, at the click on Uninstall and on the UI thread. It does
 * not when a plugin is disabled or replaced by another version.
 */
@Service(Service.Level.APP)
class UninstallWatch : PluginStateListener, Disposable {
  init {
    PluginStateManager.addStateListener(this)
  }

  override fun install(descriptor: IdeaPluginDescriptor) = Unit

  override fun uninstall(descriptor: IdeaPluginDescriptor) {
    if (descriptor.pluginId.idString != PLUGIN_ID) return
    val service = service<LocalModelService>()
    val bytes = service.runtime.downloadedBytes()
    if (bytes == 0L) return
    val answer = Messages.showDialog(
      "comp1337 downloaded llama-server and its models to this " +
        "machine, where they take ${ByteSize.text(bytes)}. Keep them " +
        "for the next time comp1337 is installed, or delete them " +
        "now?\n\nYour history and your settings are not touched " +
        "either way.",
      "Uninstall comp1337",
      arrayOf(KEEP, DELETE),
      0,
      Messages.getQuestionIcon(),
    )
    if (answer != 1) return
    service.cancelInstall()
    service.deleteDownloads { problem ->
      if (problem != null) Messages.showErrorDialog(problem, "comp1337")
    }
  }

  override fun dispose() {
    PluginStateManager.removeStateListener(this)
  }

  private companion object {
    const val PLUGIN_ID = "com.asgerjon.comp1337"
    const val KEEP = "Keep Downloads"
    const val DELETE = "Delete Downloads"
  }
}
