package com.asgerjon.comp1337.ui

import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages

/** IDE glue: the "Are you sure" dialog in front of anything deleted. */
object Ask {
  /**
   * Asks [question] under [title] and returns true only if the user
   * clicked the button named [yes], not Cancel.
   */
  fun sure(question: String, title: String, yes: String): Boolean {
    val project: Project? = null
    val answer = Messages.showYesNoDialog(
      project,
      question,
      title,
      yes,
      "Cancel",
      Messages.getQuestionIcon(),
    )
    return answer == Messages.YES
  }
}
