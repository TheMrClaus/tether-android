package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ta-f0fb: the grant row's box is Chrome's 13px checkbox under `accent-color: var(--violet-strong)` (globals.css:8464), with its
 * UA margins: measured at v0.2.40 the box starts 4 into the row and the words 28 (captures/l15/metrics.json).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class GrantBoxLookTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private val page = Color(0xFF00FF00)
    private var wordsX = 0f

    private fun row(checked: Boolean, enabled: Boolean = true): PixelMap {
        rule.setContent {
            TetherTheme(choiceFor(skin), style) {
                Box(Modifier.testTag("host").background(page)) {
                    GrantCheckbox(checked, enabled, onChange = {}, tag = "row", name = "row") {
                        Box(Modifier.onGloballyPositioned { wordsX = it.positionInRoot().x })
                    }
                }
            }
        }
        rule.waitForIdle()
        return rule.onNodeWithTag("host").captureToImage().toPixelMap()
    }

    /** The box's extent in dp: left, right, height (the pixels that are not the page). */
    private fun extent(px: PixelMap): Triple<Float, Float, Float> {
        val d = rule.density.density
        val xs = (0 until px.width).filter { px[it, px.height / 2].toArgb() != page.toArgb() }
        val mid = (xs.first() + xs.last()) / 2
        val ys = (0 until px.height).filter { px[mid, it].toArgb() != page.toArgb() }
        return Triple(xs.first() / d, (xs.last() + 1) / d, ys.size / d)
    }

    private fun assertGeometry(px: PixelMap) {
        val (left, right, height) = extent(px)
        assertEquals("the box starts", 4f, left, 0.5f)
        assertEquals("the box ends", 17f, right, 0.5f)
        assertEquals("the box is 13 tall", 13f, height, 0.5f)
        assertEquals("the words start", 28f, wordsX / rule.density.density, 0.5f)
        assertTrue("the row keeps 44", px.height / rule.density.density >= 43.9f)
    }

    private fun PixelMap.atBox(dx: Float): Int = this[((4f + dx) * rule.density.density).toInt(), height / 2].toArgb()

    @Test fun anEnabledTickedBox() {
        val px = row(checked = true)
        assertGeometry(px)
        val accent = Color(if (!skin.isDark) 0xFF075985 else if (style == VisualStyle.Classic) 0xFF7DD3FC else 0xFF7AD9F7)
        assertEquals("the edge is --accent-hover", accent.toArgb(), px.atBox(0.5f))
        assertEquals("the fill is --accent-hover", accent.toArgb(), px.atBox(1.5f))
        val d = rule.density.density
        val tick = Color(if (skin.isDark) 0xFF3B3B3B else 0xFFFFFFFF)
        assertTrue("the tick", px.has(tick, (5 * d).toInt(), (16 * d).toInt(), px.height / 2 - (5 * d).toInt(), px.height / 2 + (5 * d).toInt()))
    }

    @Test fun anEnabledUntickedBox() {
        val px = row(checked = false)
        assertGeometry(px)
        assertEquals("the edge", Color(if (skin.isDark) 0xFF858585 else 0xFF767676).toArgb(), px.atBox(0.5f))
        assertEquals("the fill", Color(if (skin.isDark) 0xFF3B3B3B else 0xFFFFFFFF).toArgb(), px.atBox(6.5f))
    }

    @Test fun aDisabledBoxHasTheSameSize() = assertGeometry(row(checked = true, enabled = false))

    @Test fun aLaterPieceStartsWhereTheWordsStart() {
        val deep = "/srv/" + "shared/fixtures/archive/2026/".repeat(100) + "tether"
        val f = ApprovalFixtures.readPath(deep)
        rule.setContent {
            ChatHost(skin, wellHeight = 760.dp, style = style) {
                ChatTranscript(projection = f.projection, tree = f.tree, showThinking = false, onFetchTurns = { _, _ -> }, zone = ChatFixtures.zone)
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("chat-transcript").performScrollToNode(hasTestTag("grant-path-piece"))
        rule.waitForIdle()
        val piece = rule.onAllNodesWithTag("grant-path-piece", useUnmergedTree = true).fetchSemanticsNodes().first()
        assertEquals(28f, (piece.children.single().boundsInRoot.left - piece.boundsInRoot.left) / rule.density.density, 0.5f)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}
