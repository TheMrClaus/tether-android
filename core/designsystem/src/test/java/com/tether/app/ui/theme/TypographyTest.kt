package com.tether.app.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.ResourceFont
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import com.tether.app.core.designsystem.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The web type scale (PLAN T3.2), table-driven per skin. Every expected value is written out
 * from the web CSS (tether 356b456: app/globals.css + app/studio.css, phone width
 * `max-width: 47.9375rem`) with the line it cascades from — independent of Typography.kt, so a
 * wrong citation or a wrong token read there fails here.
 */
class TypographyTest {

    private enum class Face { Ui, Mono }

    /** rem, weight, letter-spacing em, line-height (null = normal), uppercase, tabular-nums. */
    private data class Spec(
        val face: Face,
        val rem: Float,
        val weight: Int,
        val trackingEm: Float = 0f,
        val lineHeight: Float? = null,
        val uppercase: Boolean = false,
        val tabular: Boolean = false,
    )

    /**
     * The roles Studio does not restyle: the globals.css values it inherits (studio.css cascades
     * over globals.css, T15.5).
     */
    private val inherited: Map<String, Spec> = mapOf(
        // body — globals.css:609-610
        "body" to Spec(Face.Ui, 1f, 400),
        // .empty-workspace h1 — globals.css:11257 (clamp floor 1.7rem, 640, -0.035em), 2285 (1.18)
        "displayTitle" to Spec(Face.Ui, 1.7f, 640, -0.035f, 1.18f),
        // .md-h — globals.css:4915-4918
        "markdownH3" to Spec(Face.Ui, 1.05f, 680, lineHeight = 1.3f),
        "markdownH4" to Spec(Face.Ui, 0.98f, 680, lineHeight = 1.3f),
        "markdownH5" to Spec(Face.Ui, 0.92f, 680, lineHeight = 1.3f),
        // .md-pre code — globals.css:5032-5035
        "codeBlock" to Spec(Face.Mono, 0.8f, 400, lineHeight = 1.5f),
        // .usage-totals strong — globals.css:11748 (mono, 1.35rem), 11573 (640, tabular-nums, -0.01em)
        "numeral" to Spec(Face.Mono, 1.35f, 640, -0.01f, tabular = true),
    )

    /** The roles studio.css restyles. */
    private val studio: Map<String, Spec> = mapOf(
        // studio.css:408, 420, 671 (0.875rem / 1.55 at every width, user and agent bubbles)
        "chatBody" to Spec(Face.Ui, 0.875f, 400, lineHeight = 1.55f),
        // Theme.kt bodyMedium: the pre-L3 chat body, so a dialog or snackbar does not move with the bubble type (A3)
        "materialBody" to Spec(Face.Ui, 0.9f, 400, lineHeight = 1.8f),
        // studio.css:386-387 (focused textarea: 0.925rem / 1.6)
        "composerInput" to Spec(Face.Ui, 0.925f, 400, lineHeight = 1.6f),
        // studio.css:352 (740, -0.025em), 452 (phone 0.925rem); line-height globals.css:11742
        "screenTitle" to Spec(Face.Ui, 0.925f, 740, -0.025f, 1.45f),
        // studio.css:331 (0.78rem, 600, 1.45); tracking globals.css:11113 not reset
        "listTitle" to Spec(Face.Ui, 0.78f, 600, -0.005f, 1.45f),
        // studio.css:422, 431-432 (mono 600 0.6875rem / 1.2, tabular)
        "timestamp" to Spec(Face.Mono, 0.6875f, 600, lineHeight = 1.2f, tabular = true),
        // studio.css:279 (--font-ui, none, 0, 0.75rem; weight 720 from globals.css:2274)
        "sectionLabel" to Spec(Face.Ui, 0.75f, 720),
        // studio.css:354 (font: 600 0.65rem var(--font-ui); none; 0)
        "statusLabel" to Spec(Face.Ui, 0.65f, 600),
        // .button-primary 0.8rem / 680 (globals.css:2307-2308); --key-label-transform none / tracking 0 — studio.css:77-78
        "keyLabel" to Spec(Face.Ui, 0.8f, 680, 0f),
    )

    private fun actual(t: TetherTypography): Map<String, Pair<TextStyle, Boolean>> = mapOf(
        "body" to (t.body to false),
        "chatBody" to (t.chatBody to false),
        "materialBody" to (t.materialBody to false),
        "composerInput" to (t.composerInput to false),
        "screenTitle" to (t.screenTitle to false),
        "displayTitle" to (t.displayTitle to false),
        "markdownH3" to (t.markdownH3 to false),
        "markdownH4" to (t.markdownH4 to false),
        "markdownH5" to (t.markdownH5 to false),
        "listTitle" to (t.listTitle to false),
        "codeBlock" to (t.codeBlock to false),
        "timestamp" to (t.timestamp to false),
        "numeral" to (t.numeral to false),
        "sectionLabel" to (t.sectionLabel.style to t.sectionLabel.uppercase),
        "statusLabel" to (t.statusLabel.style to t.statusLabel.uppercase),
        "keyLabel" to (t.keyLabel.style to t.keyLabel.uppercase),
    )

    private val expected: Map<String, Spec> = inherited + studio

    private fun em(v: Float) = TextUnit(v, TextUnitType.Em)

    /** A3: Material's bodyMedium (git dialog text, editor snackbar) keeps its pre-L3 values; only chat bubbles took 0.875rem / 1.55. */
    @Test
    fun materialBodyMediumKeepsItsOldValues() {
        for (skin in TetherSkin.entries) {
            val t = typographyFor(skin)
            assertEquals(t.materialBody, materialTypography(t).bodyMedium)
            assertEquals(14.4f, materialTypography(t).bodyMedium.fontSize.value, 0.01f)
            assertEquals(1.8f, materialTypography(t).bodyMedium.lineHeight.value, 0.001f)
        }
    }

    @Test
    fun everyRoleMatchesTheWebCssInBothStudioSkins() {
        assertTrue(inherited.keys.none { it in studio.keys })
        for (skin in TetherSkin.entries) {
            val t = typographyFor(skin)
            val want = expected
            val got = actual(t)
            assertEquals("$skin roles", want.keys, got.keys)
            for ((role, spec) in want) {
                val (style, uppercase) = got.getValue(role)
                val at = "${skin.id}.$role"
                val family = if (spec.face == Face.Ui) AtkinsonHyperlegibleNext else FiraCode
                assertSame("$at family", family, style.fontFamily)
                assertEquals("$at size sp", spec.rem * 16f, style.fontSize.value, 1e-4f)
                assertTrue("$at size unit", style.fontSize.type == TextUnitType.Sp)
                assertEquals("$at weight", spec.weight, style.fontWeight?.weight)
                assertEquals("$at tracking", em(spec.trackingEm), style.letterSpacing)
                if (spec.lineHeight == null) {
                    assertEquals("$at line-height normal", TextUnit.Unspecified, style.lineHeight)
                } else {
                    assertEquals("$at line-height", em(spec.lineHeight), style.lineHeight)
                }
                assertEquals("$at half-leading", CssLineHeight, style.lineHeightStyle)
                assertEquals("$at uppercase", spec.uppercase, uppercase)
                if (spec.tabular) {
                    assertEquals("$at tnum", "tnum", style.fontFeatureSettings)
                } else {
                    assertNull("$at no font features", style.fontFeatureSettings)
                }
            }
        }
    }

    @Test
    fun studioLabelsDropUppercaseAndTracking() {
        for (skin in TetherSkin.entries) {
            val t = typographyFor(skin)
            for (label in listOf(t.sectionLabel, t.statusLabel, t.keyLabel)) {
                assertFalse("${skin.id} uppercase", label.uppercase)
                assertEquals("${skin.id} tracking", em(0f), label.style.letterSpacing)
                assertSame("${skin.id} --font-ui", AtkinsonHyperlegibleNext, label.style.fontFamily)
                assertEquals("Send", label.format("Send"))
            }
        }
    }

    @Test
    fun keyLabelIsUntrackedAndUntransformed() {
        // Studio's retired --key-label-tracking / --key-label-transform were 0 / none.
        for (skin in TetherSkin.entries) {
            val k = typographyFor(skin).keyLabel
            assertEquals(TextUnit(0f, TextUnitType.Em), k.style.letterSpacing)
            assertFalse(k.uppercase)
        }
    }

    @Test
    fun fontStacksResolveToTheBundledFaces() {
        for (skin in TetherSkin.entries) {
            val t = typographyFor(skin)
            assertSame("${skin.id} mono", FiraCode, t.mono)
            assertSame("${skin.id} ui", AtkinsonHyperlegibleNext, t.ui)
        }
        // --font-ui resolves to the bundled Atkinson Hyperlegible Next in both skins.
        for (skin in TetherSkin.entries) assertSame(skin.id, AtkinsonHyperlegibleNext, fontFamilyForStack(skin.tokens.fontUi))
        assertSame(FiraCode, fontFamilyForStack("\"JetBrains Mono Variable\", ui-monospace"))
        assertSame(FontFamily.Monospace, fontFamilyForStack("\"Nope\", ui-monospace"))
        assertSame(FontFamily.SansSerif, fontFamilyForStack("-apple-system, \"Segoe UI\""))
    }

    @Test
    fun inlineCodeIsRelativeMono() {
        val span = typographyFor(TetherSkin.StudioDark).codeInline
        assertSame(FiraCode, span.fontFamily)
        assertEquals(em(0.85f), span.fontSize) // .md-code 0.85em — globals.css:4953
    }

    @Test
    fun cssHalfLeadingIsCentred() {
        assertEquals(LineHeightStyle.Alignment.Center, CssLineHeight.alignment)
        assertEquals(LineHeightStyle.Trim.None, CssLineHeight.trim)
    }

    @Test
    fun everyFontEntryPinsItsWeightOnTheWghtAxis() {
        for ((family, res) in listOf(Archivo to R.font.archivo_variable, FiraCode to R.font.fira_code_variable)) {
            val fonts = (family as FontListFontFamily).fonts.map { it as ResourceFont }
            val range = if (family === Archivo) ArchivoWghtRange else FiraCodeWghtRange
            assertEquals(WebFontWeights.filter { it in range }, fonts.map { it.weight.weight })
            for (f in fonts) {
                assertEquals(res, f.resId)
                val settings = f.variationSettings.settings
                val expectedAxes = if (family === Archivo) listOf("wght", "wdth") else listOf("wght")
                assertEquals(expectedAxes, settings.map { it.axisName })
                assertEquals(f.weight.weight.toFloat(), settings.first().toVariationValue(null), 0f)
                if (family === Archivo) assertEquals(ArchivoDefaultWdth.toFloat(), settings[1].toVariationValue(null), 0f)
            }
        }
    }

    @Test
    fun everyRoleWeightIsADeclaredInstance() {
        for (skin in TetherSkin.entries) {
            val t = typographyFor(skin)
            for ((role, pair) in actual(t)) {
                assertTrue("${skin.id}.$role weight declared", pair.first.fontWeight!!.weight in WebFontWeights)
            }
        }
    }
}
