package com.asgerjon.comp1337.ui

import com.intellij.util.ui.JBUI
import java.awt.Component
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Insets
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.geom.Area
import javax.swing.border.Border

/**
 * IDE glue: a frame of slanted black and yellow stripes, as on the
 * tape around a building site. It goes around the Try it field.
 */
class HazardBorder : Border {
  override fun getBorderInsets(c: Component): Insets =
    JBUI.insets(THICKNESS)

  override fun isBorderOpaque(): Boolean = true

  override fun paintBorder(
    c: Component,
    g: Graphics,
    x: Int,
    y: Int,
    width: Int,
    height: Int,
  ) {
    val thick = JBUI.scale(THICKNESS)
    val stripe = JBUI.scale(STRIPE)
    val g2 = g.create() as Graphics2D
    try {
      // Only the frame is painted, not what it holds.
      val frame = Area(Rectangle(x, y, width, height))
      val hole = Rectangle(
        x + thick,
        y + thick,
        width - 2 * thick,
        height - 2 * thick,
      )
      frame.subtract(Area(hole))
      g2.clip(frame)
      g2.setRenderingHint(
        RenderingHints.KEY_ANTIALIASING,
        RenderingHints.VALUE_ANTIALIAS_ON,
      )
      g2.color = HazardLook.TAPE_BLACK
      g2.fillRect(x, y, width, height)
      g2.color = HazardLook.TAPE
      // Each stripe leans to the right over the whole height.
      var left = x - height
      while (left < x + width) {
        val xs = intArrayOf(
          left,
          left + stripe,
          left + stripe + height,
          left + height,
        )
        val ys = intArrayOf(y + height, y + height, y, y)
        g2.fillPolygon(xs, ys, 4)
        left += 2 * stripe
      }
    } finally {
      g2.dispose()
    }
  }

  private companion object {
    const val THICKNESS = 6
    const val STRIPE = 10
  }
}
