package com.tether.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The web's `--syntax-*` colours (app/tokens.css 43-44 light, 95-96 dark): the code view, the editor and the file viewer.
 *
 * They are NOT in the generated [SkinTokens]: that class is at the JVM's 255-argument-slot limit for a constructor (every
 * [Color] is a long, two slots), so nine more generated colours make `SkinTokens` fail to load (ClassFormatError). The
 * values are pinned by `SyntaxTokensTest` against the web's stylesheet.
 */
class SyntaxColors(
    val bg: Color,
    val ink: Color,
    val punct: Color,
    val keyword: Color,
    val string: Color,
    val type: Color,
    val number: Color,
    val comment: Color,
    val gutter: Color,
)

object SyntaxPalette {
    val Light = SyntaxColors(
        bg = Color(0xFFF6F8FB), ink = Color(0xFF0F172A), punct = Color(0xFF273449), keyword = Color(0xFF0369A1),
        string = Color(0xFF047857), type = Color(0xFFA85008), number = Color(0xFFBE123C), comment = Color(0xFF5D6D84), gutter = Color(0xFF617189),
    )
    val Dark = SyntaxColors(
        bg = Color(0xFF0D1016), ink = Color(0xFFE2E8F0), punct = Color(0xFFCFD7E5), keyword = Color(0xFF38BDF8),
        string = Color(0xFF34D399), type = Color(0xFFFBBF24), number = Color(0xFFF472B6), comment = Color(0xFF8492A8), gutter = Color(0xFF75829A),
    )
}

/** The syntax colours of this token set's lighting. */
val TetherTokens.syntax: SyntaxColors get() = if (skin.isDark) SyntaxPalette.Dark else SyntaxPalette.Light
