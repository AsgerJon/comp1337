package com.asgerjon.comp1337

import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity

/** IDE glue: warms the model once per IDE session, not per project. */
class WarmupStartupActivity : ProjectActivity {
  override suspend fun execute(project: Project) {
    service<LocalModelService>().engine
      .warmup(service<Comp1337Settings>().state)
  }
}
