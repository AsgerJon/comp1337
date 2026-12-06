package com.asgerjon.comp1337.ui

import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.HighlighterColors
import com.intellij.openapi.editor.colors.EditorColors
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.editor.colors.EditorColorsScheme
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.editor.highlighter.EditorHighlighterFactory
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.fileTypes.FileType
import com.intellij.ui.ColorUtil
import java.awt.Color
import java.awt.Font

/**
 * IDE glue: the colours of the Try it field, those of a building site
 * and of a crash test dummy: asphalt, yellow tape, an orange cone, a
 * white helmet. They set the field apart as the place to try things.
 *
 * The field looks the same under every theme of the IDE: the colours
 * go on a copy of a dark scheme of the IDE, so what is not named here
 * is still made for a dark background. Only the editor it is given
 * uses that copy; no scheme of the IDE itself is changed.
 */
object HazardLook {
  val ASPHALT: Color = Color(0x1B1B1B)
  val TAPE: Color = Color(0xFFD100)
  val TAPE_BLACK: Color = Color(0x111111)
  private val CONE = Color(0xFF7F11)
  private val SIGN = Color(0xFFB347)
  private val HELMET = Color(0xF4F4F4)
  private val STEEL = Color(0xC8C8C8)
  private val CONCRETE = Color(0x8C8C8C)
  private val LANE = Color(0x272727)
  private val MARKED = Color(0x6B5600)

  /** The bundled dark scheme, by its name in every JetBrains IDE. */
  private const val DARK_SCHEME = "Darcula"

  private val KEYWORDS = keys(
    DefaultLanguageHighlighterColors.KEYWORD,
    "PY.KEYWORD",
  )
  private val STRINGS = keys(
    DefaultLanguageHighlighterColors.STRING,
    "PY.STRING.U",
    "PY.STRING.B",
  )
  private val NUMBERS = keys(
    DefaultLanguageHighlighterColors.NUMBER,
    "PY.NUMBER",
    "PY.VALID_STRING_ESCAPE",
  )
  private val COMMENTS = keys(
    DefaultLanguageHighlighterColors.LINE_COMMENT,
    "PY.LINE_COMMENT",
    "PY.DOC_COMMENT",
  )
  private val SIGNS = keys(
    DefaultLanguageHighlighterColors.OPERATION_SIGN,
    "PY.OPERATION_SIGN",
    "PY.PARENTHS",
    "PY.BRACKETS",
    "PY.BRACES",
    "PY.COMMA",
    "PY.DOT",
  )

  /**
   * Gives [editor] the colours, and no other editor, and colours its
   * text as code of [type] with them. A text field outside a project
   * gets no such colouring from the IDE.
   */
  fun apply(editor: EditorEx, type: FileType) {
    val scheme = darkScheme().clone() as EditorColorsScheme
    // The gutter takes its colour from one key or the other,
    // depending on which look of the IDE is in use.
    scheme.setColor(EditorColors.EDITOR_GUTTER_BACKGROUND, TAPE)
    scheme.setColor(EditorColors.GUTTER_BACKGROUND, TAPE)
    scheme.setColor(EditorColors.LINE_NUMBERS_COLOR, TAPE_BLACK)
    scheme.setColor(EditorColors.LINE_NUMBER_ON_CARET_ROW_COLOR, TAPE_BLACK)
    scheme.setColor(EditorColors.CARET_COLOR, TAPE)
    scheme.setColor(EditorColors.CARET_ROW_COLOR, LANE)
    scheme.setColor(EditorColors.SELECTION_BACKGROUND_COLOR, MARKED)
    scheme.setColor(EditorColors.SELECTION_FOREGROUND_COLOR, HELMET)
    scheme.setAttributes(
      HighlighterColors.TEXT,
      TextAttributes(TAPE, ASPHALT, null, null, Font.PLAIN),
    )
    paint(scheme, KEYWORDS, CONE, Font.BOLD)
    paint(scheme, STRINGS, HELMET, Font.PLAIN)
    paint(scheme, NUMBERS, SIGN, Font.PLAIN)
    paint(scheme, COMMENTS, CONCRETE, Font.ITALIC)
    paint(scheme, SIGNS, STEEL, Font.PLAIN)
    // Set last: the editor reads the colours when it is given them.
    editor.colorsScheme = scheme
    editor.highlighter = EditorHighlighterFactory.getInstance()
      .createEditorHighlighter(type, scheme, null)
    editor.backgroundColor = ASPHALT
    // A text field leaves its gutter unpainted; this one is yellow.
    editor.gutterComponentEx.setPaintBackground(true)
  }

  /**
   * A dark scheme of the IDE to copy: the bundled one, or else any
   * dark one, or else the scheme in use.
   */
  private fun darkScheme(): EditorColorsScheme {
    val manager = EditorColorsManager.getInstance()
    return manager.getScheme(DARK_SCHEME)
      ?: manager.allSchemes
        .firstOrNull { ColorUtil.isDark(it.defaultBackground) }
      ?: manager.globalScheme
  }

  private fun paint(
    scheme: EditorColorsScheme,
    keys: List<TextAttributesKey>,
    colour: Color,
    style: Int,
  ) {
    for (key in keys) {
      scheme.setAttributes(
        key,
        TextAttributes(colour, null, null, null, style),
      )
    }
  }

  /** A language's key for some text, and the Python keys by name. */
  private fun keys(
    general: TextAttributesKey,
    vararg python: String,
  ): List<TextAttributesKey> =
    listOf(general) + python.map(TextAttributesKey::createTextAttributesKey)
}
