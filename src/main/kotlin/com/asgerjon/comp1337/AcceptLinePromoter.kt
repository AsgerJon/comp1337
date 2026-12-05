package com.asgerjon.comp1337

import com.intellij.openapi.actionSystem.ActionPromoter
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.DataContext

/**
 * IDE glue: when a key is bound to several actions, the IDE runs the
 * first one that is enabled. This puts [AcceptLineAction] in front of
 * whatever else has its key (navigating forward, by default). It is
 * only enabled while a suggestion is showing, so at any other time the
 * key still reaches the others.
 */
class AcceptLinePromoter : ActionPromoter {
  override fun promote(
    actions: List<AnAction>,
    context: DataContext,
  ): List<AnAction> {
    val ours = ArrayList<AnAction>()
    for (action in actions) {
      if (action is AcceptLineAction) ours.add(action)
    }
    return ours
  }
}
