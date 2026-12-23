package com.tether.app.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle

/** Every look the web has at v0.2.40: Liquid Glass and classic, light and dark. */
internal fun everyLook(): List<Array<Any>> =
    VisualStyle.entries.flatMap { style -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(style, it) } }

/** The one text layout of [node]. */
internal fun layoutOf(node: SemanticsNode): TextLayoutResult {
    val out = mutableListOf<TextLayoutResult>()
    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)!!.action!!.invoke(out)
    return out.single()
}

/** Whether any pixel of the box [x0]..[x1] x [y0]..[y1] is exactly [color]. */
internal fun PixelMap.has(color: Color, x0: Int, x1: Int, y0: Int, y1: Int): Boolean =
    (y0 until y1).any { y -> (x0 until x1).any { x -> this[x, y].toArgb() == color.toArgb() } }
