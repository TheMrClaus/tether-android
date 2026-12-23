package com.tether.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.core.designsystem.R

/**
 * Omnio Liquid Glass palette & typography tokens for Tether Android.
 *
 * Parity contract with Tether Web (`app/tokens.css`, `app/studio.css`, `app/liquid-glass.css`)
 * and Omnio TV (`liquid-glass-design-spec.md`):
 * - Dark: Obsidian Crystal Liquid Glass (`#07080B` ground, `#56CCF2` Ice Cyan, `#46ED91` Chameleon Mint)
 * - Light: Daylight Crystal Liquid Glass (`#F4F6FA` ground, `#0284C7` Ice Cyan deep, `#047857` Mint)
 * - UI Font: Self-hosted Atkinson Hyperlegible Next (Regular 400, Medium 500, SemiBold 600, Bold 700)
 * - Code Font: Fira Code Variable (`R.font.fira_code_variable`)
 */
@Immutable
data class LiquidGlassPalette(
    val isDark: Boolean,
    val ground: Color,
    val groundDeep: Color,
    val rail: Color,
    val panel: Color,
    val raised: Color,
    val code: Color,
    val inkStrong: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val accent: Color,
    val accentHover: Color,
    val accentSoft: Color,
    val accentBorder: Color,
    val onAccent: Color,
    val mint: Color,
    val mintSoft: Color,
    val mintBorder: Color,
    val wait: Color,
    val waitSoft: Color,
    val waitBorder: Color,
    val onWait: Color,
    val danger: Color,
    val dangerSoft: Color,
    val dangerBorder: Color,
    val ctaPlatinumBg: Color,
    val ctaPlatinumInk: Color,
    val glassSurfaceTop: Color,
    val glassSurfaceMid: Color,
    val glassSurfaceBottom: Color,
    val glassElevatedTop: Color,
    val glassElevatedMid: Color,
    val glassElevatedBottom: Color,
    val glassOverlayTop: Color,
    val glassOverlayMid: Color,
    val glassOverlayBottom: Color,
    val glassAccentFill: Color,
    /** `--glass-border`: the one even line round every glass surface. */
    val glassBorder: Color,
    /** `--glass-active-border`: the same line on a selected surface. */
    val glassActiveBorder: Color,
    /** `--glass-rim-bottom`: the lower inner line. */
    val glassRimBottom: Color,
    val glassSheen: Color,
    val glassCausticBottom: Color,
    val glassInnerGlint: Color,
    val glassBorderFocused: Color,
    val ambientTopLeft: Color,
    val ambientBottomRight: Color,
    val toggleOnBg: Color,
    val toggleOffBg: Color,
)

object LiquidGlassPalettes {
    val Dark = LiquidGlassPalette(
        isDark = true,
        ground = Color(0xFF07080B),
        groundDeep = Color(0xFF040507),
        rail = Color(0xFF070A11),
        panel = Color(0xFF0E121B),
        raised = Color(0xFF141925),
        code = Color(0xFF080C14),
        inkStrong = Color(0xFFF5F7FA),
        ink = Color(0xFFD5DCE6),
        inkMuted = Color(0xFF98A2B3),
        inkFaint = Color(0xFF647084),
        accent = Color(0xFF56CCF2),
        accentHover = Color(0xFF7AD9F7),
        accentSoft = Color(0xFF0E2C3D),
        accentBorder = Color(0xFF1E6C8C),
        onAccent = Color(0xFF06131A),
        mint = Color(0xFF46ED91),
        mintSoft = Color(0xFF0C291D),
        mintBorder = Color(0xFF1B6645),
        wait = Color(0xFFFBBF24),
        waitSoft = Color(0xFF29200E),
        waitBorder = Color(0xFF664C16),
        onWait = Color(0xFF120E02),
        danger = Color(0xFFFB7185),
        dangerSoft = Color(0xFF2D141B),
        dangerBorder = Color(0xFF6B2435),
        ctaPlatinumBg = Color(0xFFF5F7FA),
        ctaPlatinumInk = Color(0xFF07080B),
        glassSurfaceTop = Color(0x38243A57),
        glassSurfaceMid = Color(0x2B14243A),
        glassSurfaceBottom = Color(0x3D061022),
        glassElevatedTop = Color(0x4D2A4566),
        glassElevatedMid = Color(0x40122238),
        glassElevatedBottom = Color(0x57061022),
        glassOverlayTop = Color(0xF5121B2B),
        glassOverlayMid = Color(0xF80B111D),
        glassOverlayBottom = Color(0xFA070B14),
        glassAccentFill = Color(0x2E56CCF2),
        glassBorder = GeneratedTokens.StudioDark.glassBorder,
        glassActiveBorder = GeneratedTokens.StudioDark.glassActiveBorder,
        glassRimBottom = GeneratedTokens.StudioDark.glassRimBottom,
        glassSheen = Color(0x33FFFFFF),
        glassCausticBottom = Color(0x2456CCF2),
        glassInnerGlint = Color(0x2EFFFFFF),
        glassBorderFocused = Color(0xFF56CCF2),
        ambientTopLeft = Color(0x420E4B6B),
        ambientBottomRight = Color(0x381A2A56),
        toggleOnBg = Color(0xFF46ED91),
        toggleOffBg = Color(0xFF232C3F),
    )

    val Light = LiquidGlassPalette(
        isDark = false,
        ground = Color(0xFFF4F6FA),
        groundDeep = Color(0xFFEDF2F8),
        rail = Color(0xFFEAF0F7),
        panel = Color(0xFFFFFFFF),
        raised = Color(0xFFF8FAFD),
        code = Color(0xFFEEF3F9),
        inkStrong = Color(0xFF0D1117),
        ink = Color(0xFF1F2937),
        inkMuted = Color(0xFF4B5565),
        inkFaint = Color(0xFF7B8799),
        accent = Color(0xFF0369A1),
        accentHover = Color(0xFF075985),
        accentSoft = Color(0xFFE0F5FE),
        accentBorder = Color(0xFF56CCF2),
        onAccent = Color(0xFFFFFFFF),
        mint = Color(0xFF047857),
        mintSoft = Color(0xFFE6F9F0),
        mintBorder = Color(0xFF34D399),
        wait = Color(0xFF9A4D06),
        waitSoft = Color(0xFFFEF7E5),
        waitBorder = Color(0xFFFBBF24),
        onWait = Color(0xFFFFFFFF),
        danger = Color(0xFFBE123C),
        dangerSoft = Color(0xFFFFF1F4),
        dangerBorder = Color(0xFFFB7185),
        ctaPlatinumBg = Color(0xFF0D1117),
        ctaPlatinumInk = Color(0xFFF5F7FA),
        glassSurfaceTop = Color(0xCCFFFFFF),
        glassSurfaceMid = Color(0xB8F8FAFD),
        glassSurfaceBottom = Color(0xC2EEF4FB),
        glassElevatedTop = Color(0xADFFFFFF),
        glassElevatedMid = Color(0x8CF4F8FD),
        glassElevatedBottom = Color(0x9EEAF2FB),
        glassOverlayTop = Color(0xFAFFFFFF),
        glassOverlayMid = Color(0xF7F6FAFE),
        glassOverlayBottom = Color(0xFAECF3FC),
        glassAccentFill = Color(0x210284C7),
        glassBorder = GeneratedTokens.Studio.glassBorder,
        glassActiveBorder = GeneratedTokens.Studio.glassActiveBorder,
        glassRimBottom = GeneratedTokens.Studio.glassRimBottom,
        glassSheen = Color(0xA6FFFFFF),
        glassCausticBottom = Color(0x140369A1), // the foot of `--glass-meniscus` (exported as a string)
        glassInnerGlint = Color(0x80FFFFFF),
        glassBorderFocused = Color(0xFF0369A1),
        ambientTopLeft = Color(0x2956CCF2),
        ambientBottomRight = Color(0x1A3882F6),
        toggleOnBg = Color(0xFF10B981),
        toggleOffBg = Color(0xFFCBD5E1),
    )

    fun forMode(mode: ThemeMode, systemDark: Boolean): LiquidGlassPalette {
        val isDark = mode.resolve(systemDark).isDark
        return if (isDark) Dark else Light
    }
}

object LiquidGlassFonts {
    val AtkinsonHyperlegibleNext: FontFamily = FontFamily(
        Font(R.font.atkinson_hyperlegible_next_regular, FontWeight.Normal),
        Font(R.font.atkinson_hyperlegible_next_medium, FontWeight.Medium),
        Font(R.font.atkinson_hyperlegible_next_semibold, FontWeight.SemiBold),
        Font(R.font.atkinson_hyperlegible_next_bold, FontWeight.Bold),
    )

    val Mono: FontFamily = FontFamily(
        Font(R.font.fira_code_variable, FontWeight.Normal),
        Font(R.font.fira_code_variable, FontWeight.Medium),
        Font(R.font.fira_code_variable, FontWeight.SemiBold),
    )
}

@Immutable
data class LiquidGlassTypography(
    val display: TextStyle = TextStyle(
        fontFamily = LiquidGlassFonts.AtkinsonHyperlegibleNext,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp,
    ),
    val heading: TextStyle = TextStyle(
        fontFamily = LiquidGlassFonts.AtkinsonHyperlegibleNext,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.2).sp,
    ),
    val title: TextStyle = TextStyle(
        fontFamily = LiquidGlassFonts.AtkinsonHyperlegibleNext,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    val body: TextStyle = TextStyle(
        fontFamily = LiquidGlassFonts.AtkinsonHyperlegibleNext,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    val label: TextStyle = TextStyle(
        fontFamily = LiquidGlassFonts.AtkinsonHyperlegibleNext,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 17.sp,
    ),
    val caption: TextStyle = TextStyle(
        fontFamily = LiquidGlassFonts.AtkinsonHyperlegibleNext,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    val mono: TextStyle = TextStyle(
        fontFamily = LiquidGlassFonts.Mono,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 19.sp,
    ),
)

object LiquidGlassShapes {
    val pill = RoundedCornerShape(999.dp)
    val input = RoundedCornerShape(12.dp)
    val tile = RoundedCornerShape(14.dp)
    val card = RoundedCornerShape(18.dp)
    val dialog = RoundedCornerShape(22.dp)
}

val LocalLiquidGlassPalette = staticCompositionLocalOf { LiquidGlassPalettes.Dark }
val LocalLiquidGlassTypography = staticCompositionLocalOf { LiquidGlassTypography() }

/**
 * Provides the Omnio Liquid Glass palette, Atkinson Hyperlegible Next typography,
 * and draw-phase-only [LocalLiquidLight] for Tether Android screens.
 * Supports Light, Dark, and Follow System via [ThemeMode].
 */
@Composable
fun LiquidGlassTheme(
    mode: ThemeMode = ThemeMode.Default,
    content: @Composable () -> Unit,
) {
    val palette = LiquidGlassPalettes.forMode(mode, isSystemInDarkTheme())
    val typography = LiquidGlassTypography()
    ProvideLiquidLight {
        CompositionLocalProvider(
            LocalLiquidGlassPalette provides palette,
            LocalLiquidGlassTypography provides typography,
            content = content,
        )
    }
}
