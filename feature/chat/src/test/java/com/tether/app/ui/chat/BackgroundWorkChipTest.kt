package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.helpers.BgStopState
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val twoRows = listOf(bgRow("a"), bgRow("b", "make build"))
private val runningWork = BackgroundWorkUi(twoRows, emptyMap()) {}
private val failedWork = BackgroundWorkUi(twoRows, mapOf("task:b" to BgStopState(BgStopState.Phase.Failed, "r-b", "boom"))) {}

private fun ComposeContentTestRule.count(tag: String) = onAllNodesWithTag(tag).fetchSemanticsNodes().size
private fun ComposeContentTestRule.entries() = count(BG_LINE_TAG) to count(BG_CHIP_TAG)
private fun ComposeContentTestRule.chip() = onNodeWithTag(BG_CHIP_TAG)
private fun ComposeContentTestRule.chipBox(): Rect = chip().fetchSemanticsNode().boundsInRoot

/** ta-jfbi: the 48rem gate (globals.css:11604-11607): the line below it, the footer chip from it up, never both; nothing with no rows. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w767dp-h1024dp-xhdpi")
class BackgroundWorkBelowTheGateTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun at767OnlyTheLine() {
        rule.hostComposerLook(ComposerFixtures.idle, style, skin, work = runningWork)
        assertEquals("line to chip", 1 to 0, rule.entries())
    }

    @Test fun at767NoRowsIsNeither() {
        rule.hostComposerLook(ComposerFixtures.idle, style, skin)
        assertEquals("line to chip", 0 to 0, rule.entries())
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w768dp-h1024dp-xhdpi")
class BackgroundWorkAtTheGateTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun at768OnlyTheChip() {
        rule.hostComposerLook(ComposerFixtures.idle, style, skin, work = runningWork)
        assertEquals("line to chip", 0 to 1, rule.entries())
    }

    @Test fun at768NoRowsIsNeither() {
        rule.hostComposerLook(ComposerFixtures.idle, style, skin)
        assertEquals("line to chip", 0 to 0, rule.entries())
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}

/** The chip's box, words and place, against the web's measured chip (captures/l15 metrics, `glance` at 1024: h 44, radius 8, 12px/600). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1024dp-h768dp-xhdpi")
class BackgroundWorkChipLookTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private fun check(work: BackgroundWorkUi, words: String) {
        rule.hostComposerLook(ComposerFixtures.idle, style, skin, width = 752.dp, work = work)
        val d = rule.density.density
        val chip = rule.chipBox()
        assertEquals("height", 44f, chip.height / d, 0.1f)
        val text = rule.onNodeWithText(words, useUnmergedTree = true).fetchSemanticsNode()
        val type = layoutOf(text).layoutInput.style
        // tokens.css :58, :116 (Liquid Glass) and :171, :208 (classic): --ink and --border-strong, which --line-strong is.
        val classic = style == VisualStyle.Classic
        val ink = Color(if (classic) (if (skin.isDark) 0xFFCFD7E5 else 0xFF273449) else (if (skin.isDark) 0xFFD5DCE6 else 0xFF1F2937))
        val edge = Color(if (classic) (if (skin.isDark) 0xFF353F54 else 0xFFBCC6D6) else (if (skin.isDark) 0xFF32415C else 0xFFB6C4D8))
        assertEquals("size", 12.sp, type.fontSize)
        assertEquals("weight", FontWeight(600), type.fontWeight)
        assertEquals("ink", ink, type.color)
        // 1 border + 10 padding + the 12 glyph + the 6.4 gap before the words; 10 + 1 after them.
        assertEquals("the words' start", 29.4f, (text.boundsInRoot.left - chip.left) / d, 0.6f)
        assertEquals("the words' end", 11f, (chip.right - text.boundsInRoot.right) / d, 0.6f)
        // In the footer: 8 after the attach key, on its line, before Send.
        val attach = rule.onNode(hasContentDescription("Add attachment")).fetchSemanticsNode().boundsInRoot
        val send = rule.onNode(hasContentDescription("Send message")).fetchSemanticsNode().boundsInRoot
        assertEquals("the gap after the attach key", 8f, (chip.left - attach.right) / d, 0.6f)
        assertEquals("on the attach key's line", attach.center.y, chip.center.y, 1f)
        assertTrue("before Send", chip.right <= send.left)
        // The session totals keep their place after the chip, 8 apart.
        val totals = rule.onNodeWithTag(COMPOSER_TOTALS_TAG).fetchSemanticsNode().boundsInRoot
        assertEquals("the gap before the totals", 8f, (totals.left - chip.right) / d, 0.6f)
        val px = rule.onNodeWithTag(ComposerTag).captureToImage().toPixelMap()
        assertEquals("the left edge is --line-strong", edge.toArgb(), px[chip.left.toInt() + 1, chip.center.y.toInt()].toArgb())
        // No fill: just inside the edge is the well itself, as just outside it on the same line.
        // The glass well is a gradient: two pixels 10 apart may differ by one 8-bit step.
        val beside = px[chip.left.toInt() - 4, chip.center.y.toInt()].toArgb()
        val inside = px[chip.left.toInt() + 6, chip.center.y.toInt()].toArgb()
        for (shift in listOf(16, 8, 0)) assertEquals("no fill", ((beside ushr shift) and 0xFF).toFloat(), ((inside ushr shift) and 0xFF).toFloat(), 1f)
    }

    @Test fun running() = check(runningWork, "2 running in background")
    @Test fun failed() = check(failedWork, "2 running · 1 could not be stopped")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}

/** The chip's glyph, pixel-compared to each icon it could be: a failed stop is the triangle, running work the loader. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1024dp-h768dp-xhdpi")
class BackgroundWorkChipGlyphTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    /** Pixels of the chip's glyph that differ from a reference triangle and from a reference loader. */
    private fun differences(work: BackgroundWorkUi): Pair<Int, Int> {
        rule.setContent {
            ComposerHost(skin, null, style) {
                val ink = LocalTetherTokens.current.ink
                Column {
                    BackgroundWorkChip(work, false, null) {}
                    Box(Modifier.testTag("ref-triangle")) { Icon(TetherIcons.TriangleAlert, null, tint = ink, modifier = Modifier.size(12.dp)) }
                    Box(Modifier.testTag("ref-loader")) { Icon(TetherIcons.Loader, null, tint = ink, modifier = Modifier.size(12.dp)) }
                }
            }
        }
        rule.waitForIdle()
        val d = rule.density.density
        val side = (12 * d).toInt()
        val px = rule.onNodeWithTag(ComposerTag).captureToImage().toPixelMap()
        fun crop(x: Float, y: Float) = List(side * side) { px[x.toInt() + it % side, y.toInt() + it / side].toArgb() }
        fun at(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.let { crop(it.left, it.top) }
        val box = rule.chipBox()
        // 1 border + 10 padding in, centred.
        val glyph = crop(box.left + 11 * d, box.top + (box.height - side) / 2)
        fun differ(other: List<Int>) = glyph.indices.count { glyph[it] != other[it] }
        return differ(at("ref-triangle")) to differ(at("ref-loader"))
    }

    @Test fun aFailedStopIsTheTriangle() {
        val (triangle, loader) = differences(failedWork)
        assertTrue("nearer the triangle: $triangle differ from it, $loader from the loader", triangle < loader && triangle <= 57)
    }

    @Test fun runningWorkIsTheLoader() {
        val (triangle, loader) = differences(runningWork)
        assertTrue("nearer the loader: $loader differ from it, $triangle from the triangle", loader < triangle && loader <= 57)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}

/** The chip's words, press, spoken state, and the places that have none. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1024dp-h768dp-xhdpi")
class BackgroundWorkChipTest {
    @get:Rule val rule = createComposeRule()
    private val glass = VisualStyle.LiquidGlass
    private val light = TetherSkin.Studio

    private fun host(composerWidth: Int, work: BackgroundWorkUi = runningWork) =
        rule.hostComposerLook(ComposerFixtures.idle, glass, light, width = composerWidth.dp, work = work)

    // The container is the toolbar's content: the composer less 2 x 32 of deck, 2 x 1 of border and 2 x 10.4 of padding (86.8).
    @Test fun aContainerOver576SaysTheLongWords() {
        host(664)
        rule.onNodeWithText("2 running in background", useUnmergedTree = true).assertExists()
    }

    @Test fun aContainerUpTo576SaysTheCompactWordsAndSpeaksTheLongOnes() {
        host(662)
        rule.onNodeWithText("2 in background", useUnmergedTree = true).assertExists()
        assertEquals(listOf("2 running in background"), rule.chip().fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
    }

    @Test fun theCompactFailedWords() {
        host(600, failedWork)
        rule.onNodeWithText("2 in background · 1 not stopped", useUnmergedTree = true).assertExists()
    }

    @Test fun noManageOnTheChip() {
        host(752)
        rule.onNodeWithText(BG_LINE_MANAGE, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun pressOpensTheBandAndTheStateIsAnnounced() {
        var opened = 0
        rule.hostComposerLook(ComposerFixtures.idle, glass, light, work = runningWork, telemetryOpen = true) { opened++ }
        assertEquals("Expanded", rule.chip().fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        rule.chip().performClick()
        assertEquals(1, opened)
    }

    @Test fun theFooterKeepsItsHeight() {
        host(752)
        val attach = rule.onNode(hasContentDescription("Add attachment")).fetchSemanticsNode().boundsInRoot
        assertTrue("the chip is no taller than the attach key", rule.chipBox().height <= attach.height + 0.5f)
    }

    /** chat-view.tsx:4970: a handed-off source has no footer; the chip sits above the notice, always with the long words. */
    @Test fun aHandedOffSourceShowsItAboveTheNotice() {
        rule.hostComposerLook(ComposerFixtures.idle, glass, light, width = 600.dp, work = runningWork, session = ComposerFixtures.session.copy(handedOffTo = "s2"))
        assertEquals("line to chip", 0 to 1, rule.entries())
        rule.onNodeWithText("2 running in background", useUnmergedTree = true).assertExists()
    }

    @Test fun aHandedOffSourceHasTheChipDirectlyOnTheNotice() {
        rule.hostComposerLook(ComposerFixtures.idle, glass, light, width = 752.dp, work = runningWork, session = ComposerFixtures.session.copy(handedOffTo = "s2"))
        val d = rule.density.density
        // The notice's node is its card's content: the card's own padding (space-sm on top) lies above it, inside the card.
        val content = rule.onNodeWithTag("handoff-notice-to").fetchSemanticsNode().boundsInRoot
        assertEquals("chip bottom to the notice's content: the card's top padding and no gap", 8f, (content.top - rule.chipBox().bottom) / d, 0.5f)
    }

    /** The gate reads the measured window (the composer footer's own source), not the screen configuration (1024 here). */
    @Test fun theLineAndChipGateFollowsTheWindowWidth() {
        var window by mutableIntStateOf(767)
        rule.hostComposerLook(ComposerFixtures.idle, glass, light, work = runningWork, window = { window })
        for (w in listOf(767, 768, 390, 1024)) {
            window = w
            rule.waitForIdle()
            assertEquals("window $w: line to chip", if (w < 768) 1 to 0 else 0 to 1, rule.entries())
        }
    }

    /** ta-b118: the handed-off notice inside a side chat carries the main session's work too. */
    @Test fun aHandedOffSourceInASideChatShowsItToo() {
        rule.hostComposerLook(
            ComposerFixtures.idle, glass, light, width = 416.dp, work = runningWork,
            session = ComposerFixtures.session.copy(handedOffTo = "s2"), sideChat = SideChatEnv("release-notes", "side", 1L, "t1", 0L),
        )
        rule.onNodeWithTag("handoff-notice-to").assertExists()
        assertEquals("line to chip", 0 to 1, rule.entries())
    }

    @Test fun theSideChatShowsTheChipToo() {
        rule.hostComposerLook(ComposerFixtures.idle, glass, light, width = 416.dp, work = runningWork, sideChat = SideChatEnv("release-notes", "side", 1L, "t1", 0L))
        assertEquals("line to chip", 0 to 1, rule.entries())
    }
}

/** At 2x text the chip gives way before the keys do. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w768dp-h1024dp-xhdpi", fontScale = 2f)
class BackgroundWorkChipFontScaleTest {
    @get:Rule val rule = createComposeRule()

    @Test fun sendKeepsItsWidthAndTheChipStaysBesideIt() {
        rule.hostComposerLook(ComposerFixtures.idle, VisualStyle.LiquidGlass, TetherSkin.Studio, width = 499.dp, work = failedWork)
        val send = rule.onNode(hasContentDescription("Send message")).fetchSemanticsNode().boundsInRoot
        val chip = rule.chipBox()
        val d = rule.density.density
        assertTrue("clear of Send by the 8dp gap", chip.right <= send.left - 8 * d + 0.5f)
        val well = rule.onNodeWithTag(CHAT_COMPOSER_WELL_TAG).fetchSemanticsNode().boundsInRoot
        // 0.65rem padding inside the well's 1px border (metrics.json `send` / `well`: 11.39).
        assertEquals("Send still ends at the toolbar's right edge", well.right - 11.4f * d, send.right, 1f)
    }
}

/** The chat pane of a 1024 window (752 wide, as in the web captures); compact = a 600 pane. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1024dp-h768dp-xhdpi")
class BackgroundWorkChipScreenshotTest(private val style: VisualStyle, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private fun shoot(name: String, work: BackgroundWorkUi, width: Int) {
        rule.hostComposerLook(ComposerFixtures.idle, style, skin, width = width.dp, work = work)
        rule.shootComposerLook(name, style, skin, "tablet")
    }

    @Test fun running() = shoot("composer-bg-chip", runningWork, 752)
    @Test fun failed() = shoot("composer-bg-chip-failed", failedWork, 752)
    @Test fun compact() = shoot("composer-bg-chip-compact", runningWork, 600)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = everyLook()
    }
}
