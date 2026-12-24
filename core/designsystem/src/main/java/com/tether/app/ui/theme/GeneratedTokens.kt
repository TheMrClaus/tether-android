// GENERATED FILE — DO NOT EDIT. PLAN D9 / T3.1.
// Source: parity-corpus/tokens/design-tokens.json — tether eaeeb7ee (scripts/export-design-tokens.mjs),
// protocol v193, from app/tokens.css + app/globals.css + app/studio.css.
// Classic sets: parity-corpus/tokens/design-tokens-classic.json — tether v0.2.40 (eaeeb7ee, tools/parity/export-classic-tokens.mjs).
// Generator: tools/design-tokens. Regenerate: ./gradlew generateDesignTokens
// Drift check: ./gradlew verifyDesignTokens (wired into :core:designsystem:check).
// 2 skins, 195 tokens. Category mapping:
//   color      #hex / rgb() / rgba() / transparent -> Color (sRGB ARGB; alpha quantized like Compose's Color(Float...))
//   rgb_triple bare `r g b` channel triple (read as rgb(var(--x) / a) in CSS) -> opaque Color
//   length     px / rem length (bare 0 allowed) -> Dp; 1px = 1dp, 1rem = 16dp
//   em         em length (bare 0 allowed) -> TextUnit(Em)
//   percent    percentage -> Float fraction (86% -> 0.86)
//   duration   ms / s duration -> Int milliseconds
//   int        unitless integer -> Int
//   number     unitless number -> Float
//   easing     cubic-bezier() -> CssCubicBezier (toEasing() gives the Compose Easing)
//   shadow     box-shadow list -> List<CssShadow> (outer + inset layers; none -> empty)
//   string     no Compose equivalent (gradients, keywords, font stacks) -> resolved CSS text

package com.tether.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType

/** Provenance of the token corpus this file was generated from. */
object DesignTokenSource {
    const val TETHER_SHA: String = "eaeeb7ee"
    const val PROTOCOL_VERSION: Int = 193
    const val EXPORTER: String = "scripts/export-design-tokens.mjs"
    val SOURCES: List<String> = listOf("app/tokens.css", "app/globals.css", "app/studio.css")
}

/** Provenance of the classic ("Liquid Glass" off) sets. */
object ClassicTokenSource {
    const val TETHER_TAG: String = "v0.2.40"
    const val TETHER_SHA: String = "eaeeb7ee"
    const val EXPORTER: String = "tools/parity/export-classic-tokens.mjs"
}

/**
 * The web skins (`<html data-theme>`): Studio light and dark, in skinMap order. [isDark] is the skin's CSS
 * `color-scheme`; [systemBarColor] is its `chrome.graphite` (the web's theme-color / boot-script
 * COLORS entry), used for the status and navigation bars.
 */
enum class TetherSkin(val id: String, val isDark: Boolean, val systemBarColor: Color) {
    Studio("studio", isDark = false, systemBarColor = Color(0xFFFFFFFF)),
    StudioDark("studio-dark", isDark = true, systemBarColor = Color(0xFF0E121B)),
    ;

    /** This skin's complete token set. */
    val tokens: SkinTokens
        get() = when (this) {
            Studio -> GeneratedTokens.Studio
            StudioDark -> GeneratedTokens.StudioDark
        }

    companion object {
        fun fromId(id: String?): TetherSkin? = entries.firstOrNull { it.id == id }

        /** The web's resolveThemeSkin: concrete lighting → skin. */
        fun of(dark: Boolean): TetherSkin = if (dark) StudioDark else Studio
    }
}

/** One skin's full CSS custom-property set, typed. Backed by an immutable map to stay well below JVM's 255-slot constructor limit. */
@Immutable
class SkinTokens internal constructor(private val values: Map<String, Any?>) {
    /** `--accent` (color) */
    @Suppress("UNCHECKED_CAST")
    val accent: Color = values["--accent"] as Color
    /** `--accent-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val accentBorder: Color = values["--accent-border"] as Color
    /** `--accent-deep` (color) */
    @Suppress("UNCHECKED_CAST")
    val accentDeep: Color = values["--accent-deep"] as Color
    /** `--accent-hover` (color) */
    @Suppress("UNCHECKED_CAST")
    val accentHover: Color = values["--accent-hover"] as Color
    /** `--accent-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val accentInk: Color = values["--accent-ink"] as Color
    /** `--accent-side` (color) */
    @Suppress("UNCHECKED_CAST")
    val accentSide: Color = values["--accent-side"] as Color
    /** `--accent-soft` (color) */
    @Suppress("UNCHECKED_CAST")
    val accentSoft: Color = values["--accent-soft"] as Color
    /** `--accent-wash` (color) */
    @Suppress("UNCHECKED_CAST")
    val accentWash: Color = values["--accent-wash"] as Color
    /** `--active` (color) */
    @Suppress("UNCHECKED_CAST")
    val active: Color = values["--active"] as Color
    /** `--active-wash` (color) */
    @Suppress("UNCHECKED_CAST")
    val activeWash: Color = values["--active-wash"] as Color
    /** `--amber` (color) */
    @Suppress("UNCHECKED_CAST")
    val amber: Color = values["--amber"] as Color
    /** `--amber-wash` (color) */
    @Suppress("UNCHECKED_CAST")
    val amberWash: Color = values["--amber-wash"] as Color
    /** `--ambient-ground` (string) */
    @Suppress("UNCHECKED_CAST")
    val ambientGround: String = values["--ambient-ground"] as String
    /** `--attention-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val attentionBg: Color = values["--attention-bg"] as Color
    /** `--attention-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val attentionBorder: Color = values["--attention-border"] as Color
    /** `--attention-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val attentionInk: Color = values["--attention-ink"] as Color
    /** `--bay-floor` (color) */
    @Suppress("UNCHECKED_CAST")
    val bayFloor: Color = values["--bay-floor"] as Color
    /** `--bg-canvas` (color) */
    @Suppress("UNCHECKED_CAST")
    val bgCanvas: Color = values["--bg-canvas"] as Color
    /** `--bg-code` (color) */
    @Suppress("UNCHECKED_CAST")
    val bgCode: Color = values["--bg-code"] as Color
    /** `--bg-panel` (color) */
    @Suppress("UNCHECKED_CAST")
    val bgPanel: Color = values["--bg-panel"] as Color
    /** `--bg-rail` (color) */
    @Suppress("UNCHECKED_CAST")
    val bgRail: Color = values["--bg-rail"] as Color
    /** `--bg-raised` (color) */
    @Suppress("UNCHECKED_CAST")
    val bgRaised: Color = values["--bg-raised"] as Color
    /** `--bg-subtle` (color) */
    @Suppress("UNCHECKED_CAST")
    val bgSubtle: Color = values["--bg-subtle"] as Color
    /** `--border` (color) */
    @Suppress("UNCHECKED_CAST")
    val border: Color = values["--border"] as Color
    /** `--border-control` (color) */
    @Suppress("UNCHECKED_CAST")
    val borderControl: Color = values["--border-control"] as Color
    /** `--border-strong` (color) */
    @Suppress("UNCHECKED_CAST")
    val borderStrong: Color = values["--border-strong"] as Color
    /** `--brand-blue` (color) */
    @Suppress("UNCHECKED_CAST")
    val brandBlue: Color = values["--brand-blue"] as Color
    /** `--brand-claude` (color) */
    @Suppress("UNCHECKED_CAST")
    val brandClaude: Color = values["--brand-claude"] as Color
    /** `--brand-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val brandInk: Color = values["--brand-ink"] as Color
    /** `--brand-paper` (color) */
    @Suppress("UNCHECKED_CAST")
    val brandPaper: Color = values["--brand-paper"] as Color
    /** `--brick` (color) */
    @Suppress("UNCHECKED_CAST")
    val brick: Color = values["--brick"] as Color
    /** `--brick-deep` (color) */
    @Suppress("UNCHECKED_CAST")
    val brickDeep: Color = values["--brick-deep"] as Color
    /** `--brick-side` (color) */
    @Suppress("UNCHECKED_CAST")
    val brickSide: Color = values["--brick-side"] as Color
    /** `--brick-wash` (color) */
    @Suppress("UNCHECKED_CAST")
    val brickWash: Color = values["--brick-wash"] as Color
    /** `--browser-width` (length) */
    @Suppress("UNCHECKED_CAST")
    val browserWidth: Dp = values["--browser-width"] as Dp
    /** `--charcoal` (color) */
    @Suppress("UNCHECKED_CAST")
    val charcoal: Color = values["--charcoal"] as Color
    /** `--charcoal-side` (color) */
    @Suppress("UNCHECKED_CAST")
    val charcoalSide: Color = values["--charcoal-side"] as Color
    /** `--chat-bubble-max` (percent) */
    @Suppress("UNCHECKED_CAST")
    val chatBubbleMax: Float = values["--chat-bubble-max"] as Float
    /** `--chat-card-width` (percent) */
    @Suppress("UNCHECKED_CAST")
    val chatCardWidth: Float = values["--chat-card-width"] as Float
    /** `--chat-clamp` (length) */
    @Suppress("UNCHECKED_CAST")
    val chatClamp: Dp = values["--chat-clamp"] as Dp
    /** `--contact` (rgb_triple) */
    @Suppress("UNCHECKED_CAST")
    val contact: Color = values["--contact"] as Color
    /** `--cta-platinum-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val ctaPlatinumBg: Color = values["--cta-platinum-bg"] as Color
    /** `--cta-platinum-hover` (color) */
    @Suppress("UNCHECKED_CAST")
    val ctaPlatinumHover: Color = values["--cta-platinum-hover"] as Color
    /** `--cta-platinum-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val ctaPlatinumInk: Color = values["--cta-platinum-ink"] as Color
    /** `--danger` (color) */
    @Suppress("UNCHECKED_CAST")
    val danger: Color = values["--danger"] as Color
    /** `--danger-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val dangerBg: Color = values["--danger-bg"] as Color
    /** `--danger-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val dangerBorder: Color = values["--danger-border"] as Color
    /** `--danger-edge` (color) */
    @Suppress("UNCHECKED_CAST")
    val dangerEdge: Color = values["--danger-edge"] as Color
    /** `--danger-wash` (color) */
    @Suppress("UNCHECKED_CAST")
    val dangerWash: Color = values["--danger-wash"] as Color
    /** `--diff-add-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val diffAddBg: Color = values["--diff-add-bg"] as Color
    /** `--diff-add-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val diffAddInk: Color = values["--diff-add-ink"] as Color
    /** `--diff-del-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val diffDelBg: Color = values["--diff-del-bg"] as Color
    /** `--diff-del-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val diffDelInk: Color = values["--diff-del-ink"] as Color
    /** `--drop-overlay` (color) */
    @Suppress("UNCHECKED_CAST")
    val dropOverlay: Color = values["--drop-overlay"] as Color
    /** `--duration` (duration) */
    @Suppress("UNCHECKED_CAST")
    val duration: Int = values["--duration"] as Int
    /** `--duration-fast` (duration) */
    @Suppress("UNCHECKED_CAST")
    val durationFast: Int = values["--duration-fast"] as Int
    /** `--ease-out` (easing) */
    @Suppress("UNCHECKED_CAST")
    val easeOut: CssCubicBezier = values["--ease-out"] as CssCubicBezier
    /** `--faint` (color) */
    @Suppress("UNCHECKED_CAST")
    val faint: Color = values["--faint"] as Color
    /** `--find-match-active-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val findMatchActiveBg: Color = values["--find-match-active-bg"] as Color
    /** `--find-match-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val findMatchBg: Color = values["--find-match-bg"] as Color
    /** `--find-match-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val findMatchInk: Color = values["--find-match-ink"] as Color
    /** `--focus-glow` (color) */
    @Suppress("UNCHECKED_CAST")
    val focusGlow: Color = values["--focus-glow"] as Color
    /** `--font-mono` (string) */
    @Suppress("UNCHECKED_CAST")
    val fontMono: String = values["--font-mono"] as String
    /** `--font-ui` (string) */
    @Suppress("UNCHECKED_CAST")
    val fontUi: String = values["--font-ui"] as String
    /** `--glass-active-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassActiveBorder: Color = values["--glass-active-border"] as Color
    /** `--glass-active-fill` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassActiveFill: Color = values["--glass-active-fill"] as Color
    /** `--glass-attention-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassAttentionBorder: Color = values["--glass-attention-border"] as Color
    /** `--glass-attention-fill` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassAttentionFill: Color = values["--glass-attention-fill"] as Color
    /** `--glass-blur` (string) */
    @Suppress("UNCHECKED_CAST")
    val glassBlur: String = values["--glass-blur"] as String
    /** `--glass-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassBorder: Color = values["--glass-border"] as Color
    /** `--glass-border-hover` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassBorderHover: Color = values["--glass-border-hover"] as Color
    /** `--glass-card-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassCardBg: Color = values["--glass-card-bg"] as Color
    /** `--glass-card-hover-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassCardHoverBg: Color = values["--glass-card-hover-bg"] as Color
    /** `--glass-card-shadow` (shadow) */
    @Suppress("UNCHECKED_CAST")
    val glassCardShadow: List<CssShadow> = values["--glass-card-shadow"] as List<CssShadow>
    /** `--glass-control-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassControlBorder: Color = values["--glass-control-border"] as Color
    /** `--glass-floating-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassFloatingBg: Color = values["--glass-floating-bg"] as Color
    /** `--glass-floating-optics-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassFloatingOpticsBg: Color = values["--glass-floating-optics-bg"] as Color
    /** `--glass-floating-solid-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassFloatingSolidBg: Color = values["--glass-floating-solid-bg"] as Color
    /** `--glass-fresnel-shadow` (shadow) */
    @Suppress("UNCHECKED_CAST")
    val glassFresnelShadow: List<CssShadow> = values["--glass-fresnel-shadow"] as List<CssShadow>
    /** `--glass-meniscus` (string) */
    @Suppress("UNCHECKED_CAST")
    val glassMeniscus: String = values["--glass-meniscus"] as String
    /** `--glass-overlay-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassOverlayBg: Color = values["--glass-overlay-bg"] as Color
    /** `--glass-overlay-optics-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassOverlayOpticsBg: Color = values["--glass-overlay-optics-bg"] as Color
    /** `--glass-recessed-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassRecessedBg: Color = values["--glass-recessed-bg"] as Color
    /** `--glass-rim-bottom` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassRimBottom: Color = values["--glass-rim-bottom"] as Color
    /** `--glass-rim-top` (color) */
    @Suppress("UNCHECKED_CAST")
    val glassRimTop: Color = values["--glass-rim-top"] as Color
    /** `--graphite` (color) */
    @Suppress("UNCHECKED_CAST")
    val graphite: Color = values["--graphite"] as Color
    /** `--graphite-raised` (color) */
    @Suppress("UNCHECKED_CAST")
    val graphiteRaised: Color = values["--graphite-raised"] as Color
    /** `--ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val ink: Color = values["--ink"] as Color
    /** `--ink-faint` (color) */
    @Suppress("UNCHECKED_CAST")
    val inkFaint: Color = values["--ink-faint"] as Color
    /** `--ink-muted` (color) */
    @Suppress("UNCHECKED_CAST")
    val inkMuted: Color = values["--ink-muted"] as Color
    /** `--ink-strong` (color) */
    @Suppress("UNCHECKED_CAST")
    val inkStrong: Color = values["--ink-strong"] as Color
    /** `--inspector-width` (length) */
    @Suppress("UNCHECKED_CAST")
    val inspectorWidth: Dp = values["--inspector-width"] as Dp
    /** `--key-face` (color) */
    @Suppress("UNCHECKED_CAST")
    val keyFace: Color = values["--key-face"] as Color
    /** `--key-face-deep` (color) */
    @Suppress("UNCHECKED_CAST")
    val keyFaceDeep: Color = values["--key-face-deep"] as Color
    /** `--key-face-hover` (color) */
    @Suppress("UNCHECKED_CAST")
    val keyFaceHover: Color = values["--key-face-hover"] as Color
    /** `--key-side` (color) */
    @Suppress("UNCHECKED_CAST")
    val keySide: Color = values["--key-side"] as Color
    /** `--lg-bar` (string) */
    @Suppress("UNCHECKED_CAST")
    val lgBar: String = values["--lg-bar"] as String
    /** `--lg-card` (string) */
    @Suppress("UNCHECKED_CAST")
    val lgCard: String = values["--lg-card"] as String
    /** `--lg-dialog` (string) */
    @Suppress("UNCHECKED_CAST")
    val lgDialog: String = values["--lg-dialog"] as String
    /** `--lg-orb` (string) */
    @Suppress("UNCHECKED_CAST")
    val lgOrb: String = values["--lg-orb"] as String
    /** `--lg-pill` (string) */
    @Suppress("UNCHECKED_CAST")
    val lgPill: String = values["--lg-pill"] as String
    /** `--line` (color) */
    @Suppress("UNCHECKED_CAST")
    val line: Color = values["--line"] as Color
    /** `--line-strong` (color) */
    @Suppress("UNCHECKED_CAST")
    val lineStrong: Color = values["--line-strong"] as Color
    /** `--mineral` (color) */
    @Suppress("UNCHECKED_CAST")
    val mineral: Color = values["--mineral"] as Color
    /** `--mineral-deep` (color) */
    @Suppress("UNCHECKED_CAST")
    val mineralDeep: Color = values["--mineral-deep"] as Color
    /** `--muted` (color) */
    @Suppress("UNCHECKED_CAST")
    val muted: Color = values["--muted"] as Color
    /** `--panel-veil` (color) */
    @Suppress("UNCHECKED_CAST")
    val panelVeil: Color = values["--panel-veil"] as Color
    /** `--peer` (color) */
    @Suppress("UNCHECKED_CAST")
    val peer: Color = values["--peer"] as Color
    /** `--peer-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val peerBg: Color = values["--peer-bg"] as Color
    /** `--peer-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val peerBorder: Color = values["--peer-border"] as Color
    /** `--press-shade` (color) */
    @Suppress("UNCHECKED_CAST")
    val pressShade: Color = values["--press-shade"] as Color
    /** `--question-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val questionBg: Color = values["--question-bg"] as Color
    /** `--question-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val questionBorder: Color = values["--question-border"] as Color
    /** `--question-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val questionInk: Color = values["--question-ink"] as Color
    /** `--r-dialog` (length) */
    @Suppress("UNCHECKED_CAST")
    val rDialog: Dp = values["--r-dialog"] as Dp
    /** `--r-glass-card` (length) */
    @Suppress("UNCHECKED_CAST")
    val rGlassCard: Dp = values["--r-glass-card"] as Dp
    /** `--r-glass-dialog` (length) */
    @Suppress("UNCHECKED_CAST")
    val rGlassDialog: Dp = values["--r-glass-dialog"] as Dp
    /** `--r-lg` (length) */
    @Suppress("UNCHECKED_CAST")
    val rLg: Dp = values["--r-lg"] as Dp
    /** `--r-md` (length) */
    @Suppress("UNCHECKED_CAST")
    val rMd: Dp = values["--r-md"] as Dp
    /** `--r-pill` (length) */
    @Suppress("UNCHECKED_CAST")
    val rPill: Dp = values["--r-pill"] as Dp
    /** `--r-sm` (length) */
    @Suppress("UNCHECKED_CAST")
    val rSm: Dp = values["--r-sm"] as Dp
    /** `--r-xs` (length) */
    @Suppress("UNCHECKED_CAST")
    val rXs: Dp = values["--r-xs"] as Dp
    /** `--radius-key` (length) */
    @Suppress("UNCHECKED_CAST")
    val radiusKey: Dp = values["--radius-key"] as Dp
    /** `--radius-lg` (length) */
    @Suppress("UNCHECKED_CAST")
    val radiusLg: Dp = values["--radius-lg"] as Dp
    /** `--radius-md` (length) */
    @Suppress("UNCHECKED_CAST")
    val radiusMd: Dp = values["--radius-md"] as Dp
    /** `--radius-sm` (length) */
    @Suppress("UNCHECKED_CAST")
    val radiusSm: Dp = values["--radius-sm"] as Dp
    /** `--rail-width` (length) */
    @Suppress("UNCHECKED_CAST")
    val railWidth: Dp = values["--rail-width"] as Dp
    /** `--run` (color) */
    @Suppress("UNCHECKED_CAST")
    val run: Color = values["--run"] as Color
    /** `--run-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val runBg: Color = values["--run-bg"] as Color
    /** `--run-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val runBorder: Color = values["--run-border"] as Color
    /** `--running` (color) */
    @Suppress("UNCHECKED_CAST")
    val running: Color = values["--running"] as Color
    /** `--scene-dim` (color) */
    @Suppress("UNCHECKED_CAST")
    val sceneDim: Color = values["--scene-dim"] as Color
    /** `--scrim` (color) */
    @Suppress("UNCHECKED_CAST")
    val scrim: Color = values["--scrim"] as Color
    /** `--selection-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val selectionBg: Color = values["--selection-bg"] as Color
    /** `--selection-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val selectionInk: Color = values["--selection-ink"] as Color
    /** `--shadow-floating` (shadow) */
    @Suppress("UNCHECKED_CAST")
    val shadowFloating: List<CssShadow> = values["--shadow-floating"] as List<CssShadow>
    /** `--shadow-menu` (shadow) */
    @Suppress("UNCHECKED_CAST")
    val shadowMenu: List<CssShadow> = values["--shadow-menu"] as List<CssShadow>
    /** `--shadow-menu-a` (number) */
    @Suppress("UNCHECKED_CAST")
    val shadowMenuA: Float = values["--shadow-menu-a"] as Float
    /** `--shadow-menu-up` (shadow) */
    @Suppress("UNCHECKED_CAST")
    val shadowMenuUp: List<CssShadow> = values["--shadow-menu-up"] as List<CssShadow>
    /** `--shadow-modal` (shadow) */
    @Suppress("UNCHECKED_CAST")
    val shadowModal: List<CssShadow> = values["--shadow-modal"] as List<CssShadow>
    /** `--shadow-raised` (shadow) */
    @Suppress("UNCHECKED_CAST")
    val shadowRaised: List<CssShadow> = values["--shadow-raised"] as List<CssShadow>
    /** `--side-chat-width` (length) */
    @Suppress("UNCHECKED_CAST")
    val sideChatWidth: Dp = values["--side-chat-width"] as Dp
    /** `--slate` (color) */
    @Suppress("UNCHECKED_CAST")
    val slate: Color = values["--slate"] as Color
    /** `--space-2xl` (length) */
    @Suppress("UNCHECKED_CAST")
    val space2xl: Dp = values["--space-2xl"] as Dp
    /** `--space-lg` (length) */
    @Suppress("UNCHECKED_CAST")
    val spaceLg: Dp = values["--space-lg"] as Dp
    /** `--space-md` (length) */
    @Suppress("UNCHECKED_CAST")
    val spaceMd: Dp = values["--space-md"] as Dp
    /** `--space-sm` (length) */
    @Suppress("UNCHECKED_CAST")
    val spaceSm: Dp = values["--space-sm"] as Dp
    /** `--space-xl` (length) */
    @Suppress("UNCHECKED_CAST")
    val spaceXl: Dp = values["--space-xl"] as Dp
    /** `--space-xs` (length) */
    @Suppress("UNCHECKED_CAST")
    val spaceXs: Dp = values["--space-xs"] as Dp
    /** `--surface-2` (color) */
    @Suppress("UNCHECKED_CAST")
    val surface2: Color = values["--surface-2"] as Color
    /** `--syntax-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val syntaxBg: Color = values["--syntax-bg"] as Color
    /** `--syntax-comment` (color) */
    @Suppress("UNCHECKED_CAST")
    val syntaxComment: Color = values["--syntax-comment"] as Color
    /** `--syntax-gutter` (color) */
    @Suppress("UNCHECKED_CAST")
    val syntaxGutter: Color = values["--syntax-gutter"] as Color
    /** `--syntax-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val syntaxInk: Color = values["--syntax-ink"] as Color
    /** `--syntax-keyword` (color) */
    @Suppress("UNCHECKED_CAST")
    val syntaxKeyword: Color = values["--syntax-keyword"] as Color
    /** `--syntax-number` (color) */
    @Suppress("UNCHECKED_CAST")
    val syntaxNumber: Color = values["--syntax-number"] as Color
    /** `--syntax-punct` (color) */
    @Suppress("UNCHECKED_CAST")
    val syntaxPunct: Color = values["--syntax-punct"] as Color
    /** `--syntax-string` (color) */
    @Suppress("UNCHECKED_CAST")
    val syntaxString: Color = values["--syntax-string"] as Color
    /** `--syntax-type` (color) */
    @Suppress("UNCHECKED_CAST")
    val syntaxType: Color = values["--syntax-type"] as Color
    /** `--ti-column` (color) */
    @Suppress("UNCHECKED_CAST")
    val tiColumn: Color = values["--ti-column"] as Color
    /** `--ti-face` (color) */
    @Suppress("UNCHECKED_CAST")
    val tiFace: Color = values["--ti-face"] as Color
    /** `--ti-from-session` (color) */
    @Suppress("UNCHECKED_CAST")
    val tiFromSession: Color = values["--ti-from-session"] as Color
    /** `--ti-transcript` (color) */
    @Suppress("UNCHECKED_CAST")
    val tiTranscript: Color = values["--ti-transcript"] as Color
    /** `--tint-boost` (number) */
    @Suppress("UNCHECKED_CAST")
    val tintBoost: Float = values["--tint-boost"] as Float
    /** `--tint-lg` (color) */
    @Suppress("UNCHECKED_CAST")
    val tintLg: Color = values["--tint-lg"] as Color
    /** `--tint-line` (color) */
    @Suppress("UNCHECKED_CAST")
    val tintLine: Color = values["--tint-line"] as Color
    /** `--tint-md` (color) */
    @Suppress("UNCHECKED_CAST")
    val tintMd: Color = values["--tint-md"] as Color
    /** `--tint-rgb` (rgb_triple) */
    @Suppress("UNCHECKED_CAST")
    val tintRgb: Color = values["--tint-rgb"] as Color
    /** `--tint-sm` (color) */
    @Suppress("UNCHECKED_CAST")
    val tintSm: Color = values["--tint-sm"] as Color
    /** `--tint-xs` (color) */
    @Suppress("UNCHECKED_CAST")
    val tintXs: Color = values["--tint-xs"] as Color
    /** `--toggle-on-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val toggleOnBg: Color = values["--toggle-on-bg"] as Color
    /** `--toggle-on-glow` (color) */
    @Suppress("UNCHECKED_CAST")
    val toggleOnGlow: Color = values["--toggle-on-glow"] as Color
    /** `--update` (color) */
    @Suppress("UNCHECKED_CAST")
    val update: Color = values["--update"] as Color
    /** `--update-hover` (color) */
    @Suppress("UNCHECKED_CAST")
    val updateHover: Color = values["--update-hover"] as Color
    /** `--update-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val updateInk: Color = values["--update-ink"] as Color
    /** `--user-bubble-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val userBubbleBg: Color = values["--user-bubble-bg"] as Color
    /** `--user-bubble-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val userBubbleBorder: Color = values["--user-bubble-border"] as Color
    /** `--user-bubble-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val userBubbleInk: Color = values["--user-bubble-ink"] as Color
    /** `--utility-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val utilityInk: Color = values["--utility-ink"] as Color
    /** `--violet` (color) */
    @Suppress("UNCHECKED_CAST")
    val violet: Color = values["--violet"] as Color
    /** `--violet-deep` (color) */
    @Suppress("UNCHECKED_CAST")
    val violetDeep: Color = values["--violet-deep"] as Color
    /** `--violet-soft` (color) */
    @Suppress("UNCHECKED_CAST")
    val violetSoft: Color = values["--violet-soft"] as Color
    /** `--violet-strong` (color) */
    @Suppress("UNCHECKED_CAST")
    val violetStrong: Color = values["--violet-strong"] as Color
    /** `--violet-wash` (color) */
    @Suppress("UNCHECKED_CAST")
    val violetWash: Color = values["--violet-wash"] as Color
    /** `--wait` (color) */
    @Suppress("UNCHECKED_CAST")
    val wait: Color = values["--wait"] as Color
    /** `--wait-bg` (color) */
    @Suppress("UNCHECKED_CAST")
    val waitBg: Color = values["--wait-bg"] as Color
    /** `--wait-border` (color) */
    @Suppress("UNCHECKED_CAST")
    val waitBorder: Color = values["--wait-border"] as Color
    /** `--wait-ink` (color) */
    @Suppress("UNCHECKED_CAST")
    val waitInk: Color = values["--wait-ink"] as Color
    /** `--wait-solid` (color) */
    @Suppress("UNCHECKED_CAST")
    val waitSolid: Color = values["--wait-solid"] as Color
    /** `--warning` (color) */
    @Suppress("UNCHECKED_CAST")
    val warning: Color = values["--warning"] as Color
    /** `--white` (color) */
    @Suppress("UNCHECKED_CAST")
    val white: Color = values["--white"] as Color
    /** `--z-backdrop` (int) */
    @Suppress("UNCHECKED_CAST")
    val zBackdrop: Int = values["--z-backdrop"] as Int
    /** `--z-modal` (int) */
    @Suppress("UNCHECKED_CAST")
    val zModal: Int = values["--z-modal"] as Int
    /** `--z-sticky` (int) */
    @Suppress("UNCHECKED_CAST")
    val zSticky: Int = values["--z-sticky"] as Int
    /** `--z-toast` (int) */
    @Suppress("UNCHECKED_CAST")
    val zToast: Int = values["--z-toast"] as Int

    /** Every token keyed by its CSS name (tests compare this against the JSON). */
    fun byCssName(): Map<String, Any?> = values

    /** Returns a copy with any redeclared CSS scope overrides applied ([TokenScope]). */
    fun copy(
        faint: Color = this.faint,
        graphite: Color = this.graphite,
        graphiteRaised: Color = this.graphiteRaised,
        ink: Color = this.ink,
        keyFace: Color = this.keyFace,
        keyFaceDeep: Color = this.keyFaceDeep,
        keyFaceHover: Color = this.keyFaceHover,
        keySide: Color = this.keySide,
        line: Color = this.line,
        lineStrong: Color = this.lineStrong,
        mineral: Color = this.mineral,
        mineralDeep: Color = this.mineralDeep,
        muted: Color = this.muted,
        running: Color = this.running,
        slate: Color = this.slate,
        tintRgb: Color = this.tintRgb,
        violet: Color = this.violet,
        violetStrong: Color = this.violetStrong,
        violetWash: Color = this.violetWash,
        white: Color = this.white,
    ): SkinTokens {
        val next = LinkedHashMap(values)
        if (faint != this.faint) next["--faint"] = faint
        if (graphite != this.graphite) next["--graphite"] = graphite
        if (graphiteRaised != this.graphiteRaised) next["--graphite-raised"] = graphiteRaised
        if (ink != this.ink) next["--ink"] = ink
        if (keyFace != this.keyFace) next["--key-face"] = keyFace
        if (keyFaceDeep != this.keyFaceDeep) next["--key-face-deep"] = keyFaceDeep
        if (keyFaceHover != this.keyFaceHover) next["--key-face-hover"] = keyFaceHover
        if (keySide != this.keySide) next["--key-side"] = keySide
        if (line != this.line) next["--line"] = line
        if (lineStrong != this.lineStrong) next["--line-strong"] = lineStrong
        if (mineral != this.mineral) next["--mineral"] = mineral
        if (mineralDeep != this.mineralDeep) next["--mineral-deep"] = mineralDeep
        if (muted != this.muted) next["--muted"] = muted
        if (running != this.running) next["--running"] = running
        if (slate != this.slate) next["--slate"] = slate
        if (tintRgb != this.tintRgb) next["--tint-rgb"] = tintRgb
        if (violet != this.violet) next["--violet"] = violet
        if (violetStrong != this.violetStrong) next["--violet-strong"] = violetStrong
        if (violetWash != this.violetWash) next["--violet-wash"] = violetWash
        if (white != this.white) next["--white"] = white
        return if (next == values) this else SkinTokens(next)
    }

    override fun equals(other: Any?): Boolean = this === other || (other is SkinTokens && values == other.values)
    override fun hashCode(): Int = values.hashCode()
}

object GeneratedTokens {
    val Studio: SkinTokens = studioTokens()
    val StudioDark: SkinTokens = studioDarkTokens()
    val StudioClassic: SkinTokens = studioClassicTokens()
    val StudioDarkClassic: SkinTokens = studioDarkClassicTokens()

    /** `@media` tokens (the same in every skin), in source order. */
    val responsive: List<CssMediaToken> = listOf(
        CssMediaToken("--rail-width", "@media (min-width: 90rem)", Dp(1440f), null, Dp(320f)),
    )
}

private fun studioTokens(): SkinTokens = SkinTokens(linkedMapOf(
    "--accent" to Color(0xFF0369A1),
    "--accent-border" to Color(0xFF56CCF2),
    "--accent-deep" to Color(0xFF075985),
    "--accent-hover" to Color(0xFF075985),
    "--accent-ink" to Color(0xFFFFFFFF),
    "--accent-side" to Color(0xFF0369A1),
    "--accent-soft" to Color(0xFFE0F5FE),
    "--accent-wash" to Color(0xFFE0F5FE),
    "--active" to Color(0xFF0369A1),
    "--active-wash" to Color(0xFFE0F5FE),
    "--amber" to Color(0xFF9A4D06),
    "--amber-wash" to Color(0xFFFEF7E5),
    "--ambient-ground" to "radial-gradient(62% 46% at 22% 18%, rgba(86, 204, 242, 0.16), transparent 70%), radial-gradient(52% 44% at 86% 84%, rgba(56, 130, 246, 0.10), transparent 72%), linear-gradient(180deg, #f4f6fa 0%, #edf2f8 100%)",
    "--attention-bg" to Color(0xFFFEF7E5),
    "--attention-border" to Color(0xFFFBBF24),
    "--attention-ink" to Color(0xFF9A4D06),
    "--bay-floor" to Color(0xFFF4F6FA),
    "--bg-canvas" to Color(0xFFF4F6FA),
    "--bg-code" to Color(0xFFEEF3F9),
    "--bg-panel" to Color(0xFFFFFFFF),
    "--bg-rail" to Color(0xFFEAF0F7),
    "--bg-raised" to Color(0xFFF8FAFD),
    "--bg-subtle" to Color(0xFFE7EEF6),
    "--border" to Color(0xFFD5DFEC),
    "--border-control" to Color(0xFF7888A0),
    "--border-strong" to Color(0xFFB6C4D8),
    "--brand-blue" to Color(0xFF4D6BFE),
    "--brand-claude" to Color(0xFFD97757),
    "--brand-ink" to Color(0xFF0D0D0D),
    "--brand-paper" to Color(0xFFFFFFFF),
    "--brick" to Color(0xFFBE123C),
    "--brick-deep" to Color(0xFFA31236),
    "--brick-side" to Color(0xFFBE123C),
    "--brick-wash" to Color(0xFFFFF1F4),
    "--browser-width" to Dp(520f),
    "--charcoal" to Color(0xFFE7EEF6),
    "--charcoal-side" to Color(0xFFD5DFEC),
    "--chat-bubble-max" to 0.88f,
    "--chat-card-width" to 1f,
    "--chat-clamp" to Dp(256f),
    "--contact" to Color(0xFF0D1117),
    "--cta-platinum-bg" to Color(0xFF0D1117),
    "--cta-platinum-hover" to Color(0xFF1C2432),
    "--cta-platinum-ink" to Color(0xFFF5F7FA),
    "--danger" to Color(0xFFBE123C),
    "--danger-bg" to Color(0xFFFFF1F4),
    "--danger-border" to Color(0xFFFB7185),
    "--danger-edge" to Color(0xFFFB7185),
    "--danger-wash" to Color(0xFFFFF1F4),
    "--diff-add-bg" to Color(0xFFE6F9F0),
    "--diff-add-ink" to Color(0xFF047857),
    "--diff-del-bg" to Color(0xFFFFF1F4),
    "--diff-del-ink" to Color(0xFFBE123C),
    "--drop-overlay" to Color(0xFFE0F5FE),
    "--duration" to 200,
    "--duration-fast" to 140,
    "--ease-out" to CssCubicBezier(0.22f, 1f, 0.36f, 1f),
    "--faint" to Color(0xFF4B5565),
    "--find-match-active-bg" to Color(0xFFFFB700),
    "--find-match-bg" to Color(0xFFFFE45C),
    "--find-match-ink" to Color(0xFF1F1A05),
    "--focus-glow" to Color(0xFFE0F5FE),
    "--font-mono" to "\"Fira Code Variable\", \"JetBrains Mono Variable\", ui-monospace, monospace",
    "--font-ui" to "\"Atkinson Hyperlegible Next\", -apple-system, BlinkMacSystemFont, \"Segoe UI\", sans-serif",
    "--glass-active-border" to Color(0x7A0369A1),
    "--glass-active-fill" to Color(0x1F0369A1),
    "--glass-attention-border" to Color(0x6BD97706),
    "--glass-attention-fill" to Color(0xEBFEF7E5),
    "--glass-blur" to "blur(14px) saturate(190%)",
    "--glass-border" to Color(0x3D0369A1),
    "--glass-border-hover" to Color(0x850369A1),
    "--glass-card-bg" to Color(0xDBFFFFFF),
    "--glass-card-hover-bg" to Color(0xF5FFFFFF),
    "--glass-card-shadow" to listOf(
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(0f), spread = Dp(0f), color = Color(0xF5FFFFFF)),
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(-1f), blur = Dp(0f), spread = Dp(0f), color = Color(0x2E0369A1)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x120F172A)),
    ),
    "--glass-control-border" to Color(0xC70369A1),
    "--glass-floating-bg" to Color(0xC7FFFFFF),
    "--glass-floating-optics-bg" to Color(0xB8FFFFFF),
    "--glass-floating-solid-bg" to Color(0xFFFFFFFF),
    "--glass-fresnel-shadow" to listOf(
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(1.5f), blur = Dp(0f), spread = Dp(0f), color = Color(0xF5FFFFFF)),
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(-1.5f), blur = Dp(0f), spread = Dp(0f), color = Color(0x2E0369A1)),
        CssShadow(inset = true, offsetX = Dp(1f), offsetY = Dp(0f), blur = Dp(0f), spread = Dp(0f), color = Color(0xA6FFFFFF)),
        CssShadow(inset = true, offsetX = Dp(-1f), offsetY = Dp(0f), blur = Dp(0f), spread = Dp(0f), color = Color(0x1F0369A1)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(12f), blur = Dp(32f), spread = Dp(0f), color = Color(0x1A0F172A)),
    ),
    "--glass-meniscus" to "linear-gradient(180deg, rgba(255, 255, 255, 0.78) 0%, rgba(255, 255, 255, 0.22) 18%, rgba(224, 245, 254, 0.10) 58%, rgba(3, 105, 161, 0.08) 100%)",
    "--glass-overlay-bg" to Color(0xF7FFFFFF),
    "--glass-overlay-optics-bg" to Color(0xF7FFFFFF),
    "--glass-recessed-bg" to Color(0xD1E8EFF8),
    "--glass-rim-bottom" to Color(0x2E0369A1),
    "--glass-rim-top" to Color(0xF5FFFFFF),
    "--graphite" to Color(0xFFFFFFFF),
    "--graphite-raised" to Color(0xFFF8FAFD),
    "--ink" to Color(0xFF1F2937),
    "--ink-faint" to Color(0xFF7B8799),
    "--ink-muted" to Color(0xFF4B5565),
    "--ink-strong" to Color(0xFF0D1117),
    "--inspector-width" to Dp(288f),
    "--key-face" to Color(0xFFF8FAFD),
    "--key-face-deep" to Color(0xFFF4F6FA),
    "--key-face-hover" to Color(0xFFE7EEF6),
    "--key-side" to Color(0xFFD5DFEC),
    "--lg-bar" to "url(\"#lg-bar\") blur(2px) saturate(155%)",
    "--lg-card" to "url(\"#lg-card\") blur(2.4px) saturate(150%)",
    "--lg-dialog" to "url(\"#lg-dialog\") blur(2.8px) saturate(150%)",
    "--lg-orb" to "url(\"#lg-orb\") blur(1.6px) saturate(160%)",
    "--lg-pill" to "url(\"#lg-pill\") blur(1.8px) saturate(155%)",
    "--line" to Color(0xFFD5DFEC),
    "--line-strong" to Color(0xFFB6C4D8),
    "--mineral" to Color(0xFFF4F6FA),
    "--mineral-deep" to Color(0xFFEEF3F9),
    "--muted" to Color(0xFF4B5565),
    "--panel-veil" to Color(0xFFFFFFFF),
    "--peer" to Color(0xFF6D28D9),
    "--peer-bg" to Color(0xFFF5F3FF),
    "--peer-border" to Color(0xFFC4B5FD),
    "--press-shade" to Color(0x3D0D1117),
    "--question-bg" to Color(0xFFE0F5FE),
    "--question-border" to Color(0xFF56CCF2),
    "--question-ink" to Color(0xFF0369A1),
    "--r-dialog" to Dp(12f),
    "--r-glass-card" to Dp(16f),
    "--r-glass-dialog" to Dp(20f),
    "--r-lg" to Dp(10f),
    "--r-md" to Dp(8f),
    "--r-pill" to Dp(9999f),
    "--r-sm" to Dp(6f),
    "--r-xs" to Dp(4f),
    "--radius-key" to Dp(8f),
    "--radius-lg" to Dp(16f),
    "--radius-md" to Dp(12f),
    "--radius-sm" to Dp(8f),
    "--rail-width" to Dp(272f),
    "--run" to Color(0xFF047857),
    "--run-bg" to Color(0xFFE6F9F0),
    "--run-border" to Color(0xFF34D399),
    "--running" to Color(0xFF047857),
    "--scene-dim" to Color(0x57141D2E),
    "--scrim" to Color(0x6B0D1117),
    "--selection-bg" to Color(0xFF0369A1),
    "--selection-ink" to Color(0xFFFFFFFF),
    "--shadow-floating" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(12f), blur = Dp(40f), spread = Dp(-12f), color = Color(0x330E1A32)),
    ),
    "--shadow-menu" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x1F0D1117)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(4f), spread = Dp(0f), color = Color(0x0F0D1117)),
    ),
    "--shadow-menu-a" to 0.12f,
    "--shadow-menu-up" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(-8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x1F0D1117)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(2f), blur = Dp(6f), spread = Dp(0f), color = Color(0x0F0D1117)),
    ),
    "--shadow-modal" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(24f), blur = Dp(90f), spread = Dp(-20f), color = Color(0x4D0E1A32)),
    ),
    "--shadow-raised" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(2f), spread = Dp(0f), color = Color(0x08142341)),
    ),
    "--side-chat-width" to Dp(416f),
    "--slate" to Color(0xFFE7EEF6),
    "--space-2xl" to Dp(32f),
    "--space-lg" to Dp(16f),
    "--space-md" to Dp(12f),
    "--space-sm" to Dp(8f),
    "--space-xl" to Dp(24f),
    "--space-xs" to Dp(4f),
    "--surface-2" to Color(0xFFF8FAFD),
    "--syntax-bg" to Color(0xFFF8FAFD),
    "--syntax-comment" to Color(0xFF5B697E),
    "--syntax-gutter" to Color(0xFF617189),
    "--syntax-ink" to Color(0xFF0D1117),
    "--syntax-keyword" to Color(0xFF0369A1),
    "--syntax-number" to Color(0xFFBE123C),
    "--syntax-punct" to Color(0xFF1F2937),
    "--syntax-string" to Color(0xFF047857),
    "--syntax-type" to Color(0xFFA85008),
    "--ti-column" to Color(0xFFF8FAFD),
    "--ti-face" to Color(0xFFFFFFFF),
    "--ti-from-session" to Color(0xFFF5F3FF),
    "--ti-transcript" to Color(0xFFFFFFFF),
    "--tint-boost" to 1f,
    "--tint-lg" to Color(0x1A0D1117),
    "--tint-line" to Color(0x1F0D1117),
    "--tint-md" to Color(0x0F0D1117),
    "--tint-rgb" to Color(0xFF0D1117),
    "--tint-sm" to Color(0x080D1117),
    "--tint-xs" to Color(0x040D1117),
    "--toggle-on-bg" to Color(0xFF10B981),
    "--toggle-on-glow" to Color(0x4710B981),
    "--update" to Color(0xFFD92D20),
    "--update-hover" to Color(0xFFB42318),
    "--update-ink" to Color(0xFFFFFFFF),
    "--user-bubble-bg" to Color(0xFFE0F5FE),
    "--user-bubble-border" to Color(0xFFE0F5FE),
    "--user-bubble-ink" to Color(0xFF0D1117),
    "--utility-ink" to Color(0xFF1F2937),
    "--violet" to Color(0xFF0369A1),
    "--violet-deep" to Color(0xFF075985),
    "--violet-soft" to Color(0xFFE0F5FE),
    "--violet-strong" to Color(0xFF075985),
    "--violet-wash" to Color(0xFFE0F5FE),
    "--wait" to Color(0xFF9A4D06),
    "--wait-bg" to Color(0xFFFEF7E5),
    "--wait-border" to Color(0xFFFBBF24),
    "--wait-ink" to Color(0xFFFFFFFF),
    "--wait-solid" to Color(0xFF9A4D06),
    "--warning" to Color(0xFF9A4D06),
    "--white" to Color(0xFF0D1117),
    "--z-backdrop" to 40,
    "--z-modal" to 50,
    "--z-sticky" to 20,
    "--z-toast" to 60,
))

private fun studioDarkTokens(): SkinTokens = SkinTokens(linkedMapOf(
    "--accent" to Color(0xFF56CCF2),
    "--accent-border" to Color(0xFF1E6C8C),
    "--accent-deep" to Color(0xFF7AD9F7),
    "--accent-hover" to Color(0xFF7AD9F7),
    "--accent-ink" to Color(0xFF06131A),
    "--accent-side" to Color(0xFF56CCF2),
    "--accent-soft" to Color(0xFF0E2C3D),
    "--accent-wash" to Color(0xFF0E2C3D),
    "--active" to Color(0xFF56CCF2),
    "--active-wash" to Color(0xFF0E2C3D),
    "--amber" to Color(0xFFFBBF24),
    "--amber-wash" to Color(0xFF29200E),
    "--ambient-ground" to "radial-gradient(64% 48% at 22% 18%, rgba(14, 75, 107, 0.26), transparent 70%), radial-gradient(56% 46% at 86% 84%, rgba(26, 42, 86, 0.22), transparent 72%), linear-gradient(180deg, #07080b 0%, #070a11 78%, #040507 100%)",
    "--attention-bg" to Color(0xFF29200E),
    "--attention-border" to Color(0xFF664C16),
    "--attention-ink" to Color(0xFFFBBF24),
    "--bay-floor" to Color(0xFF07080B),
    "--bg-canvas" to Color(0xFF07080B),
    "--bg-code" to Color(0xFF080C14),
    "--bg-panel" to Color(0xFF0E121B),
    "--bg-rail" to Color(0xFF070A11),
    "--bg-raised" to Color(0xFF141925),
    "--bg-subtle" to Color(0xFF1C2333),
    "--border" to Color(0xFF1E283B),
    "--border-control" to Color(0xFF5D6E8A),
    "--border-strong" to Color(0xFF32415C),
    "--brand-blue" to Color(0xFF4D6BFE),
    "--brand-claude" to Color(0xFFD97757),
    "--brand-ink" to Color(0xFF0D0D0D),
    "--brand-paper" to Color(0xFFFFFFFF),
    "--brick" to Color(0xFFFB7185),
    "--brick-deep" to Color(0xFFFA8597),
    "--brick-side" to Color(0xFFFB7185),
    "--brick-wash" to Color(0xFF2D141B),
    "--browser-width" to Dp(520f),
    "--charcoal" to Color(0xFF1C2333),
    "--charcoal-side" to Color(0xFF1E283B),
    "--chat-bubble-max" to 0.88f,
    "--chat-card-width" to 1f,
    "--chat-clamp" to Dp(256f),
    "--contact" to Color(0xFF07080B),
    "--cta-platinum-bg" to Color(0xFFF5F7FA),
    "--cta-platinum-hover" to Color(0xFFFFFFFF),
    "--cta-platinum-ink" to Color(0xFF07080B),
    "--danger" to Color(0xFFFB7185),
    "--danger-bg" to Color(0xFF2D141B),
    "--danger-border" to Color(0xFF6B2435),
    "--danger-edge" to Color(0xFF6B2435),
    "--danger-wash" to Color(0xFF2D141B),
    "--diff-add-bg" to Color(0xFF0C291D),
    "--diff-add-ink" to Color(0xFF46ED91),
    "--diff-del-bg" to Color(0xFF2D141B),
    "--diff-del-ink" to Color(0xFFFB7185),
    "--drop-overlay" to Color(0xFF0E2C3D),
    "--duration" to 200,
    "--duration-fast" to 140,
    "--ease-out" to CssCubicBezier(0.22f, 1f, 0.36f, 1f),
    "--faint" to Color(0xFF98A2B3),
    "--find-match-active-bg" to Color(0xFFFFD21F),
    "--find-match-bg" to Color(0xFFC2A63A),
    "--find-match-ink" to Color(0xFF1F1A05),
    "--focus-glow" to Color(0xFF0E2C3D),
    "--font-mono" to "\"Fira Code Variable\", \"JetBrains Mono Variable\", ui-monospace, monospace",
    "--font-ui" to "\"Atkinson Hyperlegible Next\", -apple-system, BlinkMacSystemFont, \"Segoe UI\", sans-serif",
    "--glass-active-border" to Color(0x8C56CCF2),
    "--glass-active-fill" to Color(0x2956CCF2),
    "--glass-attention-border" to Color(0x7AFBBF24),
    "--glass-attention-fill" to Color(0xD62A200D),
    "--glass-blur" to "blur(14px) saturate(190%)",
    "--glass-border" to Color(0x5C56CCF2),
    "--glass-border-hover" to Color(0x9E56CCF2),
    "--glass-card-bg" to Color(0xB80E1524),
    "--glass-card-hover-bg" to Color(0xD6141D30),
    "--glass-card-shadow" to listOf(
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(0f), spread = Dp(0f), color = Color(0x47FFFFFF)),
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(-1f), blur = Dp(0f), spread = Dp(0f), color = Color(0x3356CCF2)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(12f), blur = Dp(32f), spread = Dp(0f), color = Color(0x66000000)),
    ),
    "--glass-control-border" to Color(0x8556CCF2),
    "--glass-floating-bg" to Color(0xC20E121B),
    "--glass-floating-optics-bg" to Color(0xAD0E121B),
    "--glass-floating-solid-bg" to Color(0xFF0E121B),
    "--glass-fresnel-shadow" to listOf(
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(1.5f), blur = Dp(0f), spread = Dp(0f), color = Color(0x8FFFFFFF)),
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(-1.5f), blur = Dp(0f), spread = Dp(0f), color = Color(0x5756CCF2)),
        CssShadow(inset = true, offsetX = Dp(1f), offsetY = Dp(0f), blur = Dp(0f), spread = Dp(0f), color = Color(0x3D56CCF2)),
        CssShadow(inset = true, offsetX = Dp(-1f), offsetY = Dp(0f), blur = Dp(0f), spread = Dp(0f), color = Color(0x2E56CCF2)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(16f), blur = Dp(40f), spread = Dp(0f), color = Color(0x85000000)),
    ),
    "--glass-meniscus" to "linear-gradient(180deg, rgba(255, 255, 255, 0.20) 0%, rgba(42, 69, 102, 0.36) 5%, rgba(18, 34, 56, 0.18) 52%, rgba(86, 204, 242, 0.14) 100%)",
    "--glass-overlay-bg" to Color(0xF50E121B),
    "--glass-overlay-optics-bg" to Color(0xF50E121B),
    "--glass-recessed-bg" to Color(0xC2070A12),
    "--glass-rim-bottom" to Color(0x5756CCF2),
    "--glass-rim-top" to Color(0x8FFFFFFF),
    "--graphite" to Color(0xFF0E121B),
    "--graphite-raised" to Color(0xFF141925),
    "--ink" to Color(0xFFD5DCE6),
    "--ink-faint" to Color(0xFF647084),
    "--ink-muted" to Color(0xFF98A2B3),
    "--ink-strong" to Color(0xFFF5F7FA),
    "--inspector-width" to Dp(288f),
    "--key-face" to Color(0xFF141925),
    "--key-face-deep" to Color(0xFF07080B),
    "--key-face-hover" to Color(0xFF1C2333),
    "--key-side" to Color(0xFF1E283B),
    "--lg-bar" to "url(\"#lg-bar\") blur(2px) saturate(155%)",
    "--lg-card" to "url(\"#lg-card\") blur(2.4px) saturate(150%)",
    "--lg-dialog" to "url(\"#lg-dialog\") blur(2.8px) saturate(150%)",
    "--lg-orb" to "url(\"#lg-orb\") blur(1.6px) saturate(160%)",
    "--lg-pill" to "url(\"#lg-pill\") blur(1.8px) saturate(155%)",
    "--line" to Color(0xFF1E283B),
    "--line-strong" to Color(0xFF32415C),
    "--mineral" to Color(0xFF07080B),
    "--mineral-deep" to Color(0xFF080C14),
    "--muted" to Color(0xFF98A2B3),
    "--panel-veil" to Color(0xFF0E121B),
    "--peer" to Color(0xFFC4B5FD),
    "--peer-bg" to Color(0xFF1A1730),
    "--peer-border" to Color(0xFF4C3D87),
    "--press-shade" to Color(0x8007080B),
    "--question-bg" to Color(0xFF0E2C3D),
    "--question-border" to Color(0xFF1E6C8C),
    "--question-ink" to Color(0xFF56CCF2),
    "--r-dialog" to Dp(12f),
    "--r-glass-card" to Dp(16f),
    "--r-glass-dialog" to Dp(20f),
    "--r-lg" to Dp(10f),
    "--r-md" to Dp(8f),
    "--r-pill" to Dp(9999f),
    "--r-sm" to Dp(6f),
    "--r-xs" to Dp(4f),
    "--radius-key" to Dp(8f),
    "--radius-lg" to Dp(16f),
    "--radius-md" to Dp(12f),
    "--radius-sm" to Dp(8f),
    "--rail-width" to Dp(272f),
    "--run" to Color(0xFF46ED91),
    "--run-bg" to Color(0xFF0C291D),
    "--run-border" to Color(0xFF1B6645),
    "--running" to Color(0xFF46ED91),
    "--scene-dim" to Color(0x6B060A14),
    "--scrim" to Color(0xAD07080B),
    "--selection-bg" to Color(0xFF56CCF2),
    "--selection-ink" to Color(0xFF06131A),
    "--shadow-floating" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(12f), blur = Dp(40f), spread = Dp(-12f), color = Color(0x330E1A32)),
    ),
    "--shadow-menu" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x5207080B)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(4f), spread = Dp(0f), color = Color(0x2907080B)),
    ),
    "--shadow-menu-a" to 0.32f,
    "--shadow-menu-up" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(-8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x5207080B)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(2f), blur = Dp(6f), spread = Dp(0f), color = Color(0x2907080B)),
    ),
    "--shadow-modal" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(24f), blur = Dp(90f), spread = Dp(-20f), color = Color(0x4D0E1A32)),
    ),
    "--shadow-raised" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(2f), spread = Dp(0f), color = Color(0x08142341)),
    ),
    "--side-chat-width" to Dp(416f),
    "--slate" to Color(0xFF1C2333),
    "--space-2xl" to Dp(32f),
    "--space-lg" to Dp(16f),
    "--space-md" to Dp(12f),
    "--space-sm" to Dp(8f),
    "--space-xl" to Dp(24f),
    "--space-xs" to Dp(4f),
    "--surface-2" to Color(0xFF141925),
    "--syntax-bg" to Color(0xFF080C14),
    "--syntax-comment" to Color(0xFF8F98AA),
    "--syntax-gutter" to Color(0xFF727C90),
    "--syntax-ink" to Color(0xFFEEF2F8),
    "--syntax-keyword" to Color(0xFF56CCF2),
    "--syntax-number" to Color(0xFFF472B6),
    "--syntax-punct" to Color(0xFFCFD7E5),
    "--syntax-string" to Color(0xFF46ED91),
    "--syntax-type" to Color(0xFFFBBF24),
    "--ti-column" to Color(0xFF0E121B),
    "--ti-face" to Color(0xFF141925),
    "--ti-from-session" to Color(0xFF1A1730),
    "--ti-transcript" to Color(0xFF07080B),
    "--tint-boost" to 1f,
    "--tint-lg" to Color(0x1AF5F7FA),
    "--tint-line" to Color(0x1FF5F7FA),
    "--tint-md" to Color(0x0FF5F7FA),
    "--tint-rgb" to Color(0xFFF5F7FA),
    "--tint-sm" to Color(0x08F5F7FA),
    "--tint-xs" to Color(0x04F5F7FA),
    "--toggle-on-bg" to Color(0xFF46ED91),
    "--toggle-on-glow" to Color(0x5746ED91),
    "--update" to Color(0xFFF04438),
    "--update-hover" to Color(0xFFD92D20),
    "--update-ink" to Color(0xFFFFFFFF),
    "--user-bubble-bg" to Color(0xFF0E2C3D),
    "--user-bubble-border" to Color(0xFF0E2C3D),
    "--user-bubble-ink" to Color(0xFFF5F7FA),
    "--utility-ink" to Color(0xFFD5DCE6),
    "--violet" to Color(0xFF56CCF2),
    "--violet-deep" to Color(0xFF7AD9F7),
    "--violet-soft" to Color(0xFF0E2C3D),
    "--violet-strong" to Color(0xFF7AD9F7),
    "--violet-wash" to Color(0xFF0E2C3D),
    "--wait" to Color(0xFFFBBF24),
    "--wait-bg" to Color(0xFF29200E),
    "--wait-border" to Color(0xFF664C16),
    "--wait-ink" to Color(0xFF120E02),
    "--wait-solid" to Color(0xFFFBBF24),
    "--warning" to Color(0xFFFBBF24),
    "--white" to Color(0xFFF5F7FA),
    "--z-backdrop" to 40,
    "--z-modal" to 50,
    "--z-sticky" to 20,
    "--z-toast" to 60,
))

private fun studioClassicTokens(): SkinTokens = SkinTokens(linkedMapOf(
    "--accent" to Color(0xFF0369A1),
    "--accent-border" to Color(0xFF7DD3FC),
    "--accent-deep" to Color(0xFF075985),
    "--accent-hover" to Color(0xFF075985),
    "--accent-ink" to Color(0xFFFFFFFF),
    "--accent-side" to Color(0xFF0369A1),
    "--accent-soft" to Color(0xFFE0F2FE),
    "--accent-wash" to Color(0xFFE0F2FE),
    "--active" to Color(0xFF0369A1),
    "--active-wash" to Color(0xFFE0F2FE),
    "--amber" to Color(0xFF9A4D06),
    "--amber-wash" to Color(0xFFFEF7E5),
    "--ambient-ground" to "radial-gradient(62% 46% at 22% 18%, rgba(86, 204, 242, 0.16), transparent 70%), radial-gradient(52% 44% at 86% 84%, rgba(56, 130, 246, 0.10), transparent 72%), linear-gradient(180deg, #f4f6fa 0%, #edf2f8 100%)",
    "--attention-bg" to Color(0xFFFEF7E5),
    "--attention-border" to Color(0xFFFBBF24),
    "--attention-ink" to Color(0xFF9A4D06),
    "--bay-floor" to Color(0xFFEEF1F5),
    "--bg-canvas" to Color(0xFFEEF1F5),
    "--bg-code" to Color(0xFFEEF1F5),
    "--bg-panel" to Color(0xFFFFFFFF),
    "--bg-rail" to Color(0xFFE7EBF2),
    "--bg-raised" to Color(0xFFF6F8FB),
    "--bg-subtle" to Color(0xFFE7EBF2),
    "--border" to Color(0xFFD8DFE9),
    "--border-control" to Color(0xFF7A889E),
    "--border-strong" to Color(0xFFBCC6D6),
    "--brand-blue" to Color(0xFF4D6BFE),
    "--brand-claude" to Color(0xFFD97757),
    "--brand-ink" to Color(0xFF0D0D0D),
    "--brand-paper" to Color(0xFFFFFFFF),
    "--brick" to Color(0xFFBE123C),
    "--brick-deep" to Color(0xFFA41339),
    "--brick-side" to Color(0xFFBE123C),
    "--brick-wash" to Color(0xFFFFF1F4),
    "--browser-width" to Dp(520f),
    "--charcoal" to Color(0xFFE7EBF2),
    "--charcoal-side" to Color(0xFFD8DFE9),
    "--chat-bubble-max" to 0.88f,
    "--chat-card-width" to 1f,
    "--chat-clamp" to Dp(256f),
    "--contact" to Color(0xFF0F172A),
    "--cta-platinum-bg" to Color(0xFF0D1117),
    "--cta-platinum-hover" to Color(0xFF1C2432),
    "--cta-platinum-ink" to Color(0xFFF5F7FA),
    "--danger" to Color(0xFFBE123C),
    "--danger-bg" to Color(0xFFFFF1F4),
    "--danger-border" to Color(0xFFFB7185),
    "--danger-edge" to Color(0xFFFB7185),
    "--danger-wash" to Color(0xFFFFF1F4),
    "--diff-add-bg" to Color(0xFFE8F8F1),
    "--diff-add-ink" to Color(0xFF047857),
    "--diff-del-bg" to Color(0xFFFFF1F4),
    "--diff-del-ink" to Color(0xFFBE123C),
    "--drop-overlay" to Color(0xFFE0F2FE),
    "--duration" to 200,
    "--duration-fast" to 140,
    "--ease-out" to CssCubicBezier(0.22f, 1f, 0.36f, 1f),
    "--faint" to Color(0xFF4F5F77),
    "--find-match-active-bg" to Color(0xFFFFB700),
    "--find-match-bg" to Color(0xFFFFE45C),
    "--find-match-ink" to Color(0xFF1F1A05),
    "--focus-glow" to Color(0xFFE0F2FE),
    "--font-mono" to "\"Fira Code Variable\", \"JetBrains Mono Variable\", ui-monospace, monospace",
    "--font-ui" to "\"Atkinson Hyperlegible Next\", -apple-system, BlinkMacSystemFont, \"Segoe UI\", sans-serif",
    "--glass-active-border" to Color(0x7A0369A1),
    "--glass-active-fill" to Color(0x1F0369A1),
    "--glass-attention-border" to Color(0x6BD97706),
    "--glass-attention-fill" to Color(0xEBFEF7E5),
    "--glass-blur" to "blur(14px) saturate(190%)",
    "--glass-border" to Color(0x3D0369A1),
    "--glass-border-hover" to Color(0x850369A1),
    "--glass-card-bg" to Color(0xDBFFFFFF),
    "--glass-card-hover-bg" to Color(0xF5FFFFFF),
    "--glass-card-shadow" to listOf(
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(0f), spread = Dp(0f), color = Color(0xF5FFFFFF)),
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(-1f), blur = Dp(0f), spread = Dp(0f), color = Color(0x2E0369A1)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x120F172A)),
    ),
    "--glass-control-border" to Color(0xC70369A1),
    "--glass-floating-bg" to Color(0xC7FFFFFF),
    "--glass-floating-optics-bg" to Color(0xB8FFFFFF),
    "--glass-floating-solid-bg" to Color(0xFFFFFFFF),
    "--glass-fresnel-shadow" to listOf(
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(1.5f), blur = Dp(0f), spread = Dp(0f), color = Color(0xF5FFFFFF)),
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(-1.5f), blur = Dp(0f), spread = Dp(0f), color = Color(0x2E0369A1)),
        CssShadow(inset = true, offsetX = Dp(1f), offsetY = Dp(0f), blur = Dp(0f), spread = Dp(0f), color = Color(0xA6FFFFFF)),
        CssShadow(inset = true, offsetX = Dp(-1f), offsetY = Dp(0f), blur = Dp(0f), spread = Dp(0f), color = Color(0x1F0369A1)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(12f), blur = Dp(32f), spread = Dp(0f), color = Color(0x1A0F172A)),
    ),
    "--glass-meniscus" to "linear-gradient(180deg, rgba(255, 255, 255, 0.78) 0%, rgba(255, 255, 255, 0.22) 18%, rgba(224, 245, 254, 0.10) 58%, rgba(3, 105, 161, 0.08) 100%)",
    "--glass-overlay-bg" to Color(0xF7FFFFFF),
    "--glass-overlay-optics-bg" to Color(0xF7FFFFFF),
    "--glass-recessed-bg" to Color(0xD1E8EFF8),
    "--glass-rim-bottom" to Color(0x2E0369A1),
    "--glass-rim-top" to Color(0xF5FFFFFF),
    "--graphite" to Color(0xFFFFFFFF),
    "--graphite-raised" to Color(0xFFF6F8FB),
    "--ink" to Color(0xFF273449),
    "--ink-faint" to Color(0xFF8896AB),
    "--ink-muted" to Color(0xFF4F5F77),
    "--ink-strong" to Color(0xFF0F172A),
    "--inspector-width" to Dp(288f),
    "--key-face" to Color(0xFFF6F8FB),
    "--key-face-deep" to Color(0xFFEEF1F5),
    "--key-face-hover" to Color(0xFFE7EBF2),
    "--key-side" to Color(0xFFD8DFE9),
    "--lg-bar" to "url(\"#lg-bar\") blur(2px) saturate(155%)",
    "--lg-card" to "url(\"#lg-card\") blur(2.4px) saturate(150%)",
    "--lg-dialog" to "url(\"#lg-dialog\") blur(2.8px) saturate(150%)",
    "--lg-orb" to "url(\"#lg-orb\") blur(1.6px) saturate(160%)",
    "--lg-pill" to "url(\"#lg-pill\") blur(1.8px) saturate(155%)",
    "--line" to Color(0xFFD8DFE9),
    "--line-strong" to Color(0xFFBCC6D6),
    "--mineral" to Color(0xFFEEF1F5),
    "--mineral-deep" to Color(0xFFEEF1F5),
    "--muted" to Color(0xFF4F5F77),
    "--panel-veil" to Color(0xFFFFFFFF),
    "--peer" to Color(0xFF6D28D9),
    "--peer-bg" to Color(0xFFF5F3FF),
    "--peer-border" to Color(0xFFC4B5FD),
    "--press-shade" to Color(0x3D0F172A),
    "--question-bg" to Color(0xFFE0F2FE),
    "--question-border" to Color(0xFF7DD3FC),
    "--question-ink" to Color(0xFF0369A1),
    "--r-dialog" to Dp(12f),
    "--r-glass-card" to Dp(16f),
    "--r-glass-dialog" to Dp(20f),
    "--r-lg" to Dp(10f),
    "--r-md" to Dp(8f),
    "--r-pill" to Dp(9999f),
    "--r-sm" to Dp(6f),
    "--r-xs" to Dp(4f),
    "--radius-key" to Dp(8f),
    "--radius-lg" to Dp(16f),
    "--radius-md" to Dp(12f),
    "--radius-sm" to Dp(8f),
    "--rail-width" to Dp(272f),
    "--run" to Color(0xFF047857),
    "--run-bg" to Color(0xFFE8F8F1),
    "--run-border" to Color(0xFF34D399),
    "--running" to Color(0xFF047857),
    "--scene-dim" to Color(0x57141D2E),
    "--scrim" to Color(0x6B0F172A),
    "--selection-bg" to Color(0xFF0369A1),
    "--selection-ink" to Color(0xFFFFFFFF),
    "--shadow-floating" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(12f), blur = Dp(40f), spread = Dp(-12f), color = Color(0x330E1A32)),
    ),
    "--shadow-menu" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x1F0F172A)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(4f), spread = Dp(0f), color = Color(0x0F0F172A)),
    ),
    "--shadow-menu-a" to 0.12f,
    "--shadow-menu-up" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(-8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x1F0F172A)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(2f), blur = Dp(6f), spread = Dp(0f), color = Color(0x0F0F172A)),
    ),
    "--shadow-modal" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(24f), blur = Dp(90f), spread = Dp(-20f), color = Color(0x4D0E1A32)),
    ),
    "--shadow-raised" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(2f), spread = Dp(0f), color = Color(0x08142341)),
    ),
    "--side-chat-width" to Dp(416f),
    "--slate" to Color(0xFFE7EBF2),
    "--space-2xl" to Dp(32f),
    "--space-lg" to Dp(16f),
    "--space-md" to Dp(12f),
    "--space-sm" to Dp(8f),
    "--space-xl" to Dp(24f),
    "--space-xs" to Dp(4f),
    "--surface-2" to Color(0xFFF6F8FB),
    "--syntax-bg" to Color(0xFFF6F8FB),
    "--syntax-comment" to Color(0xFF5D6D84),
    "--syntax-gutter" to Color(0xFF617189),
    "--syntax-ink" to Color(0xFF0F172A),
    "--syntax-keyword" to Color(0xFF0369A1),
    "--syntax-number" to Color(0xFFBE123C),
    "--syntax-punct" to Color(0xFF273449),
    "--syntax-string" to Color(0xFF047857),
    "--syntax-type" to Color(0xFFA85008),
    "--ti-column" to Color(0xFFF6F8FB),
    "--ti-face" to Color(0xFFFFFFFF),
    "--ti-from-session" to Color(0xFFF5F3FF),
    "--ti-transcript" to Color(0xFFFFFFFF),
    "--tint-boost" to 1f,
    "--tint-lg" to Color(0x1A0F172A),
    "--tint-line" to Color(0x1F0F172A),
    "--tint-md" to Color(0x0F0F172A),
    "--tint-rgb" to Color(0xFF0F172A),
    "--tint-sm" to Color(0x080F172A),
    "--tint-xs" to Color(0x040F172A),
    "--toggle-on-bg" to Color(0xFF10B981),
    "--toggle-on-glow" to Color(0x4710B981),
    "--update" to Color(0xFFD92D20),
    "--update-hover" to Color(0xFFB42318),
    "--update-ink" to Color(0xFFFFFFFF),
    "--user-bubble-bg" to Color(0xFFE0F2FE),
    "--user-bubble-border" to Color(0xFFE0F2FE),
    "--user-bubble-ink" to Color(0xFF0F172A),
    "--utility-ink" to Color(0xFF273449),
    "--violet" to Color(0xFF0369A1),
    "--violet-deep" to Color(0xFF075985),
    "--violet-soft" to Color(0xFFE0F2FE),
    "--violet-strong" to Color(0xFF075985),
    "--violet-wash" to Color(0xFFE0F2FE),
    "--wait" to Color(0xFF9A4D06),
    "--wait-bg" to Color(0xFFFEF7E5),
    "--wait-border" to Color(0xFFFBBF24),
    "--wait-ink" to Color(0xFFFFFFFF),
    "--wait-solid" to Color(0xFF9A4D06),
    "--warning" to Color(0xFF9A4D06),
    "--white" to Color(0xFF0F172A),
    "--z-backdrop" to 40,
    "--z-modal" to 50,
    "--z-sticky" to 20,
    "--z-toast" to 60,
))

private fun studioDarkClassicTokens(): SkinTokens = SkinTokens(linkedMapOf(
    "--accent" to Color(0xFF38BDF8),
    "--accent-border" to Color(0xFF075985),
    "--accent-deep" to Color(0xFF7DD3FC),
    "--accent-hover" to Color(0xFF7DD3FC),
    "--accent-ink" to Color(0xFF06131C),
    "--accent-side" to Color(0xFF38BDF8),
    "--accent-soft" to Color(0xFF102A3C),
    "--accent-wash" to Color(0xFF102A3C),
    "--active" to Color(0xFF38BDF8),
    "--active-wash" to Color(0xFF102A3C),
    "--amber" to Color(0xFFFBBF24),
    "--amber-wash" to Color(0xFF29200E),
    "--ambient-ground" to "radial-gradient(64% 48% at 22% 18%, rgba(14, 75, 107, 0.26), transparent 70%), radial-gradient(56% 46% at 86% 84%, rgba(26, 42, 86, 0.22), transparent 72%), linear-gradient(180deg, #07080b 0%, #070a11 78%, #040507 100%)",
    "--attention-bg" to Color(0xFF29200E),
    "--attention-border" to Color(0xFF664C16),
    "--attention-ink" to Color(0xFFFBBF24),
    "--bay-floor" to Color(0xFF0A0C10),
    "--bg-canvas" to Color(0xFF0A0C10),
    "--bg-code" to Color(0xFF0D1016),
    "--bg-panel" to Color(0xFF11141B),
    "--bg-rail" to Color(0xFF0D1016),
    "--bg-raised" to Color(0xFF171C26),
    "--bg-subtle" to Color(0xFF1C222E),
    "--border" to Color(0xFF232A38),
    "--border-control" to Color(0xFF626E83),
    "--border-strong" to Color(0xFF353F54),
    "--brand-blue" to Color(0xFF4D6BFE),
    "--brand-claude" to Color(0xFFD97757),
    "--brand-ink" to Color(0xFF0D0D0D),
    "--brand-paper" to Color(0xFFFFFFFF),
    "--brick" to Color(0xFFFB7185),
    "--brick-deep" to Color(0xFFFA8597),
    "--brick-side" to Color(0xFFFB7185),
    "--brick-wash" to Color(0xFF2D141B),
    "--browser-width" to Dp(520f),
    "--charcoal" to Color(0xFF1C222E),
    "--charcoal-side" to Color(0xFF232A38),
    "--chat-bubble-max" to 0.88f,
    "--chat-card-width" to 1f,
    "--chat-clamp" to Dp(256f),
    "--contact" to Color(0xFF0A0C10),
    "--cta-platinum-bg" to Color(0xFFF5F7FA),
    "--cta-platinum-hover" to Color(0xFFFFFFFF),
    "--cta-platinum-ink" to Color(0xFF07080B),
    "--danger" to Color(0xFFFB7185),
    "--danger-bg" to Color(0xFF2D141B),
    "--danger-border" to Color(0xFF6B2435),
    "--danger-edge" to Color(0xFF6B2435),
    "--danger-wash" to Color(0xFF2D141B),
    "--diff-add-bg" to Color(0xFF0E261F),
    "--diff-add-ink" to Color(0xFF34D399),
    "--diff-del-bg" to Color(0xFF2D141B),
    "--diff-del-ink" to Color(0xFFFB7185),
    "--drop-overlay" to Color(0xFF102A3C),
    "--duration" to 200,
    "--duration-fast" to 140,
    "--ease-out" to CssCubicBezier(0.22f, 1f, 0.36f, 1f),
    "--faint" to Color(0xFF8F9BB0),
    "--find-match-active-bg" to Color(0xFFFFD21F),
    "--find-match-bg" to Color(0xFFC2A63A),
    "--find-match-ink" to Color(0xFF1F1A05),
    "--focus-glow" to Color(0xFF102A3C),
    "--font-mono" to "\"Fira Code Variable\", \"JetBrains Mono Variable\", ui-monospace, monospace",
    "--font-ui" to "\"Atkinson Hyperlegible Next\", -apple-system, BlinkMacSystemFont, \"Segoe UI\", sans-serif",
    "--glass-active-border" to Color(0x8C56CCF2),
    "--glass-active-fill" to Color(0x2956CCF2),
    "--glass-attention-border" to Color(0x7AFBBF24),
    "--glass-attention-fill" to Color(0xD62A200D),
    "--glass-blur" to "blur(14px) saturate(190%)",
    "--glass-border" to Color(0x5C56CCF2),
    "--glass-border-hover" to Color(0x9E56CCF2),
    "--glass-card-bg" to Color(0xB80E1524),
    "--glass-card-hover-bg" to Color(0xD6141D30),
    "--glass-card-shadow" to listOf(
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(0f), spread = Dp(0f), color = Color(0x47FFFFFF)),
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(-1f), blur = Dp(0f), spread = Dp(0f), color = Color(0x3356CCF2)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(12f), blur = Dp(32f), spread = Dp(0f), color = Color(0x66000000)),
    ),
    "--glass-control-border" to Color(0x8556CCF2),
    "--glass-floating-bg" to Color(0xC20E121B),
    "--glass-floating-optics-bg" to Color(0xAD0E121B),
    "--glass-floating-solid-bg" to Color(0xFF0E121B),
    "--glass-fresnel-shadow" to listOf(
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(1.5f), blur = Dp(0f), spread = Dp(0f), color = Color(0x8FFFFFFF)),
        CssShadow(inset = true, offsetX = Dp(0f), offsetY = Dp(-1.5f), blur = Dp(0f), spread = Dp(0f), color = Color(0x5756CCF2)),
        CssShadow(inset = true, offsetX = Dp(1f), offsetY = Dp(0f), blur = Dp(0f), spread = Dp(0f), color = Color(0x3D56CCF2)),
        CssShadow(inset = true, offsetX = Dp(-1f), offsetY = Dp(0f), blur = Dp(0f), spread = Dp(0f), color = Color(0x2E56CCF2)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(16f), blur = Dp(40f), spread = Dp(0f), color = Color(0x85000000)),
    ),
    "--glass-meniscus" to "linear-gradient(180deg, rgba(255, 255, 255, 0.20) 0%, rgba(42, 69, 102, 0.36) 5%, rgba(18, 34, 56, 0.18) 52%, rgba(86, 204, 242, 0.14) 100%)",
    "--glass-overlay-bg" to Color(0xF50E121B),
    "--glass-overlay-optics-bg" to Color(0xF50E121B),
    "--glass-recessed-bg" to Color(0xC2070A12),
    "--glass-rim-bottom" to Color(0x5756CCF2),
    "--glass-rim-top" to Color(0x8FFFFFFF),
    "--graphite" to Color(0xFF11141B),
    "--graphite-raised" to Color(0xFF171C26),
    "--ink" to Color(0xFFCFD7E5),
    "--ink-faint" to Color(0xFF4F5B72),
    "--ink-muted" to Color(0xFF8F9BB0),
    "--ink-strong" to Color(0xFFF3F6FB),
    "--inspector-width" to Dp(288f),
    "--key-face" to Color(0xFF171C26),
    "--key-face-deep" to Color(0xFF0A0C10),
    "--key-face-hover" to Color(0xFF1C222E),
    "--key-side" to Color(0xFF232A38),
    "--lg-bar" to "url(\"#lg-bar\") blur(2px) saturate(155%)",
    "--lg-card" to "url(\"#lg-card\") blur(2.4px) saturate(150%)",
    "--lg-dialog" to "url(\"#lg-dialog\") blur(2.8px) saturate(150%)",
    "--lg-orb" to "url(\"#lg-orb\") blur(1.6px) saturate(160%)",
    "--lg-pill" to "url(\"#lg-pill\") blur(1.8px) saturate(155%)",
    "--line" to Color(0xFF232A38),
    "--line-strong" to Color(0xFF353F54),
    "--mineral" to Color(0xFF0A0C10),
    "--mineral-deep" to Color(0xFF0D1016),
    "--muted" to Color(0xFF8F9BB0),
    "--panel-veil" to Color(0xFF11141B),
    "--peer" to Color(0xFFC4B5FD),
    "--peer-bg" to Color(0xFF1A1730),
    "--peer-border" to Color(0xFF4C3D87),
    "--press-shade" to Color(0x800A0C10),
    "--question-bg" to Color(0xFF102A3C),
    "--question-border" to Color(0xFF075985),
    "--question-ink" to Color(0xFF38BDF8),
    "--r-dialog" to Dp(12f),
    "--r-glass-card" to Dp(16f),
    "--r-glass-dialog" to Dp(20f),
    "--r-lg" to Dp(10f),
    "--r-md" to Dp(8f),
    "--r-pill" to Dp(9999f),
    "--r-sm" to Dp(6f),
    "--r-xs" to Dp(4f),
    "--radius-key" to Dp(8f),
    "--radius-lg" to Dp(16f),
    "--radius-md" to Dp(12f),
    "--radius-sm" to Dp(8f),
    "--rail-width" to Dp(272f),
    "--run" to Color(0xFF34D399),
    "--run-bg" to Color(0xFF0E261F),
    "--run-border" to Color(0xFF1B5443),
    "--running" to Color(0xFF34D399),
    "--scene-dim" to Color(0x6B060A14),
    "--scrim" to Color(0xAD0A0C10),
    "--selection-bg" to Color(0xFF38BDF8),
    "--selection-ink" to Color(0xFF06131C),
    "--shadow-floating" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(12f), blur = Dp(40f), spread = Dp(-12f), color = Color(0x330E1A32)),
    ),
    "--shadow-menu" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x520A0C10)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(4f), spread = Dp(0f), color = Color(0x290A0C10)),
    ),
    "--shadow-menu-a" to 0.32f,
    "--shadow-menu-up" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(-8f), blur = Dp(24f), spread = Dp(0f), color = Color(0x520A0C10)),
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(2f), blur = Dp(6f), spread = Dp(0f), color = Color(0x290A0C10)),
    ),
    "--shadow-modal" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(24f), blur = Dp(90f), spread = Dp(-20f), color = Color(0x4D0E1A32)),
    ),
    "--shadow-raised" to listOf(
        CssShadow(inset = false, offsetX = Dp(0f), offsetY = Dp(1f), blur = Dp(2f), spread = Dp(0f), color = Color(0x08142341)),
    ),
    "--side-chat-width" to Dp(416f),
    "--slate" to Color(0xFF1C222E),
    "--space-2xl" to Dp(32f),
    "--space-lg" to Dp(16f),
    "--space-md" to Dp(12f),
    "--space-sm" to Dp(8f),
    "--space-xl" to Dp(24f),
    "--space-xs" to Dp(4f),
    "--surface-2" to Color(0xFF171C26),
    "--syntax-bg" to Color(0xFF0D1016),
    "--syntax-comment" to Color(0xFF8492A8),
    "--syntax-gutter" to Color(0xFF75829A),
    "--syntax-ink" to Color(0xFFE2E8F0),
    "--syntax-keyword" to Color(0xFF38BDF8),
    "--syntax-number" to Color(0xFFF472B6),
    "--syntax-punct" to Color(0xFFCFD7E5),
    "--syntax-string" to Color(0xFF34D399),
    "--syntax-type" to Color(0xFFFBBF24),
    "--ti-column" to Color(0xFF11141B),
    "--ti-face" to Color(0xFF171C26),
    "--ti-from-session" to Color(0xFF1A1730),
    "--ti-transcript" to Color(0xFF0A0C10),
    "--tint-boost" to 1f,
    "--tint-lg" to Color(0x1AF3F6FB),
    "--tint-line" to Color(0x1FF3F6FB),
    "--tint-md" to Color(0x0FF3F6FB),
    "--tint-rgb" to Color(0xFFF3F6FB),
    "--tint-sm" to Color(0x08F3F6FB),
    "--tint-xs" to Color(0x04F3F6FB),
    "--toggle-on-bg" to Color(0xFF46ED91),
    "--toggle-on-glow" to Color(0x5746ED91),
    "--update" to Color(0xFFF04438),
    "--update-hover" to Color(0xFFD92D20),
    "--update-ink" to Color(0xFFFFFFFF),
    "--user-bubble-bg" to Color(0xFF102A3C),
    "--user-bubble-border" to Color(0xFF102A3C),
    "--user-bubble-ink" to Color(0xFFF3F6FB),
    "--utility-ink" to Color(0xFFCFD7E5),
    "--violet" to Color(0xFF38BDF8),
    "--violet-deep" to Color(0xFF7DD3FC),
    "--violet-soft" to Color(0xFF102A3C),
    "--violet-strong" to Color(0xFF7DD3FC),
    "--violet-wash" to Color(0xFF102A3C),
    "--wait" to Color(0xFFFBBF24),
    "--wait-bg" to Color(0xFF29200E),
    "--wait-border" to Color(0xFF664C16),
    "--wait-ink" to Color(0xFF120E02),
    "--wait-solid" to Color(0xFFFBBF24),
    "--warning" to Color(0xFFFBBF24),
    "--white" to Color(0xFFF3F6FB),
    "--z-backdrop" to 40,
    "--z-modal" to 50,
    "--z-sticky" to 20,
    "--z-toast" to 60,
))
