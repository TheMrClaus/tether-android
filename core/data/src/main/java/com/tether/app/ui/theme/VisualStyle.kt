package com.tether.app.ui.theme

/**
 * The visual presentation layer (tether v0.2.40 `lib/theme-mode.ts` TetherVisualStyle,
 * Settings → Appearance "Liquid Glass"): frosted glass (the default) or the classic flat theme.
 * Stored beside the theme mode; lighting and style are independent.
 */
enum class VisualStyle(val id: String) {
    LiquidGlass("liquid-glass"),
    Classic("classic"),
    ;

    companion object {
        /** Web default (`visualStyle: "liquid-glass"`). */
        val Default = LiquidGlass

        /** The web's normalizeVisualStyle: only the exact "classic" opts out; anything else is Liquid Glass. */
        fun fromId(id: String?): VisualStyle = if (id == Classic.id) Classic else LiquidGlass
    }
}
