package com.tether.app.ui.statusline

import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.Composable
import com.tether.app.ui.statusline.screenshots.BoardEnv
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-cto2: the tablet header's ctx pill (studio.css:1935-1941; context-gauge.tsx:55-82; workspace-header.tsx:77, 161-167).
 * Web: `ctxLabel = reading ? "NN% ctx" : "— ctx"`; no reading draws no ring (only the text); a hairline `--line-strong`
 * key at rest, `--accent-border` + `--accent-soft` + an inset ring when pressed; under 48rem of header width the word goes
 * and the key is the 44 dp square the container rule leaves (`padding: 0`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ContextGaugeCtxPillTest {
    @get:Rule val rule = createComposeRule()

    private val metrics = TelemetryMetrics(contextPercent = 82.0, contextTokens = 164_000.0, contextWindow = 200_000.0)

    @Composable
    private fun Pill(m: TelemetryMetrics?, open: Boolean? = false, showLabel: Boolean = true, tag: String = "g") =
        ContextGauge(m, showLabel = showLabel, pressed = open, onClick = {}, ctxPill = true, env = BoardEnv, modifier = Modifier.testTag(tag))

    @Test fun aReadingPrintsPercentAndCtx() {
        rule.setContent { TetherTheme { Pill(metrics) } }
        rule.onNodeWithText("82% ctx").assertIsDisplayed()
        rule.onNodeWithText("Telemetry").assertDoesNotExist()
    }

    @Test fun noReadingPrintsTheWordlessDashAndNoRing() {
        rule.setContent { TetherTheme { androidx.compose.foundation.layout.Column { Pill(metrics, tag = "a"); Pill(null, tag = "b") } } }
        rule.onNodeWithText("— ctx").assertIsDisplayed()
        val withRing = rule.onNodeWithTag("a").fetchSemanticsNode().boundsInRoot.width
        val without = rule.onNodeWithTag("b").fetchSemanticsNode().boundsInRoot.width
        // The ring (18 dp + the 8 dp gap) is absent without a reading, whatever the text widths: the no-reading key is the narrower.
        assertTrue("no ring without a reading: $without < $withRing", without < withRing)
    }

    @Test fun theWordlessStepKeepsTheKeyAsA44SquareAndNoText() {
        rule.setContent { TetherTheme { Pill(metrics, showLabel = false) } }
        rule.onNodeWithText("82% ctx").assertDoesNotExist()
        val b = rule.onNodeWithTag("g").fetchSemanticsNode().boundsInRoot
        val dp = 420f / 160f
        assertEquals("44 dp wide (padding 0: the ring only)", 44f * dp, b.width, 1f)
        assertEquals("44 dp tall", 44f * dp, b.height, 1f)
    }

    @Test fun restHasAHairlineAndOpenHasTheAccentPlate() {
        var open by androidx.compose.runtime.mutableStateOf(false)
        var line = 0
        var accentSoft = 0
        rule.setContent {
            val t = LocalTetherTokens.current
            line = t.css.lineStrong.toArgb()
            accentSoft = t.css.accentSoft.toArgb()
            TetherTheme { Pill(metrics, open = open) }
        }
        val h = rule.onNodeWithTag("g").captureToImage().let { it.height }
        fun px(x: Int, y: Int) = rule.onNodeWithTag("g").captureToImage().toPixelMap()[x, y]
        val restEdge = px(1, h / 2)
        val restFace = px(12, h / 2)
        // The capture is composited on an opaque backdrop, so the checks are relative: the edge differs from the face (a hairline is drawn).
        assertNotEquals("rest: a --line-strong hairline is drawn at the edge", restFace, restEdge)
        open = true
        rule.waitForIdle()
        val openEdge = px(1, h / 2)
        val openFace = px(12, h / 2)
        assertNotEquals("open: the hairline is --accent-border, not --line-strong", restEdge, openEdge)
        assertNotEquals("open: the --accent-soft plate changes the face", restFace, openFace)
        assertTrue("tokens resolved", line != 0 || accentSoft != 0)
    }

    // ta-m1pa: context-gauge.tsx:42-44, one name per case.
    private val readingName = "82% ctx · Context 82% full · 164K of 200K tokens"
    private val noReadingName = "— ctx · Session telemetry"

    @Test fun theNamePutsTheLabelBeforeTheReading() {
        rule.setContent { TetherTheme { Pill(metrics) } }
        rule.onNodeWithTag("g").assertContentDescriptionEquals(readingName)
    }

    @Test fun aZeroPercentReadingStillLeadsTheName() {
        rule.setContent { TetherTheme { Pill(TelemetryMetrics(contextPercent = 0.0, contextTokens = 0.0, contextWindow = 200_000.0)) } }
        rule.onNodeWithTag("g").assertContentDescriptionEquals("0% ctx · Context 0% full · 0 of 200K tokens")
    }

    @Test fun theNameWithoutAReadingKeepsTheDashLabel() {
        rule.setContent { TetherTheme { Pill(null) } }
        rule.onNodeWithTag("g").assertContentDescriptionEquals(noReadingName)
    }

    @Test fun theWordlessStepKeepsBothNames() {
        rule.setContent {
            TetherTheme { androidx.compose.foundation.layout.Column { Pill(metrics, showLabel = false, tag = "a"); Pill(null, showLabel = false, tag = "b") } }
        }
        rule.onNodeWithTag("a").assertContentDescriptionEquals(readingName)
        rule.onNodeWithTag("b").assertContentDescriptionEquals(noReadingName)
    }

    @Test fun thePhonePillNamesThePercentBeforeTheReading() {
        rule.setContent { TetherTheme { PhonePill(TelemetryMetrics(contextPercent = 45.0, contextTokens = 123_000.0, contextWindow = 1_000_000.0)) } }
        rule.onNodeWithTag("g").assertContentDescriptionEquals("45% · Context 45% full · 123K of 1M tokens")
    }

    @Test fun thePhonePillWithoutAReadingSaysTheTitleAlone() {
        rule.setContent { TetherTheme { PhonePill(null) } }
        rule.onNodeWithTag("g").assertContentDescriptionEquals("Session details (context not reported)")
    }

    @Test fun theStaleQualifierStaysLast() {
        rule.setContent {
            TetherTheme {
                ContextGauge(metrics, onClick = {}, ctxPill = true, env = BoardEnv, stale = "Saved copy · updated 12 min ago", modifier = Modifier.testTag("g"))
            }
        }
        rule.onNodeWithTag("g").assertContentDescriptionEquals("$readingName, Saved copy · updated 12 min ago")
    }

    /** The phone session bar's pill with MainShell's title. */
    @Composable
    private fun PhonePill(m: TelemetryMetrics?) =
        ContextGauge(m, pressed = false, onClick = {}, pill = true, title = "Session details (context not reported)", env = BoardEnv, modifier = Modifier.testTag("g"))

    /** studio.css:1930 `min-height: 2rem`: the key is drawn 32 dp tall, centred in the 44 dp band (not on the header hairline). */
    @Test fun theKeyIsDrawn32DpTallCentredInTheBand() {
        rule.setContent { TetherTheme { Pill(metrics) } }
        val img = rule.onNodeWithTag("g").captureToImage()
        val d = rule.density.density
        val map = img.toPixelMap()
        val backdrop = map[0, 0]   // outside the rounded corner
        val rows = (0 until img.height).filter { y -> (0 until img.width).any { x -> map[x, y] != backdrop } }
        assertEquals("the node is the 44 dp touch target", Math.round(44 * d), img.height)
        val want = Math.round(32 * d)
        assertTrue("drawn height ${rows.last() - rows.first() + 1} ~ $want", kotlin.math.abs((rows.last() - rows.first() + 1) - want) <= 1)
        assertTrue("centred: top ${rows.first()}", kotlin.math.abs(rows.first() - (img.height - want) / 2) <= 1)
    }
}
