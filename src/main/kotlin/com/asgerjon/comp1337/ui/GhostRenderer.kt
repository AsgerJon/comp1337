package com.asgerjon.comp1337.ui

import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorCustomElementRenderer
import com.intellij.openapi.editor.Inlay
import com.intellij.openapi.editor.colors.EditorFontType
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.ui.JBColor
import java.awt.Font
import java.awt.Graphics
import java.awt.Rectangle

/**
 * IDE glue: paints [lines] of a suggestion in grey inside an editor, the
 * way inline completions look: not part of the text until accepted.
 */
class GhostRenderer(private val lines: List<String>) :
  EditorCustomElementRenderer {
  override fun calcWidthInPixels(inlay: Inlay<*>): Int {
    val editor = inlay.editor
    val metrics = editor.contentComponent.getFontMetrics(font(editor))
    var widest = 1
    for (line in lines) {
      widest = maxOf(widest, metrics.stringWidth(line))
    }
    return widest
  }

  override fun calcHeightInPixels(inlay: Inlay<*>): Int =
    inlay.editor.lineHeight * lines.size

  override fun paint(
    inlay: Inlay<*>,
    g: Graphics,
    targetRegion: Rectangle,
    textAttributes: TextAttributes,
  ) {
    val editor = inlay.editor
    g.font = font(editor)
    g.color = JBColor.GRAY
    var y = targetRegion.y + editor.ascent
    for (line in lines) {
      g.drawString(line, targetRegion.x, y)
      y += editor.lineHeight
    }
  }

  private fun font(editor: Editor): Font =
    editor.colorsScheme.getFont(EditorFontType.PLAIN)
}
