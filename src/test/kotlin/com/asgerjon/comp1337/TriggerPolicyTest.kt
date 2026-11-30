package com.asgerjon.comp1337

import com.intellij.codeInsight.inline.completion.InlineCompletionEvent
import com.intellij.codeInsight.inline.completion.TypingEvent
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.editor.Caret
import com.intellij.openapi.editor.Editor
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TriggerPolicyTest {
  private inline fun <reified T> stub(): T =
    Proxy.newProxyInstance(
      T::class.java.classLoader,
      arrayOf(T::class.java),
    ) { _, _, _ -> null } as T

  private val editor: Editor = stub()

  @Test
  fun typingTriggersWithDebounce() {
    val event = InlineCompletionEvent.DocumentChange(
      TypingEvent.OneSymbol('a', 0),
      editor,
    )
    assertTrue(TriggerPolicy.accepts(event))
    assertFalse(TriggerPolicy.isDirect(event))
  }

  @Test
  fun explicitCallTriggersWithoutDebounce() {
    val event = InlineCompletionEvent.DirectCall(
      editor,
      stub<Caret>(),
      stub<DataContext>(),
    )
    assertTrue(TriggerPolicy.accepts(event))
    assertTrue(TriggerPolicy.isDirect(event))
  }

  @Test
  fun otherEventsDoNotTrigger() {
    val event = InlineCompletionEvent.Backspace(editor)
    assertFalse(TriggerPolicy.accepts(event))
    assertFalse(TriggerPolicy.isDirect(event))
  }
}
