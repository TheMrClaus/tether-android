package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import kotlinx.coroutines.runBlocking
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

// A getter: RoborazziOptions needs the Robolectric sandbox, which the enum's class init is outside of.
private val exactCompare get() = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

private val logoTiles = listOf(
    HarnessTileUi("claude", "Claude", null, true, 3),
    HarnessTileUi("codex", "Codex", null, true, 2),
    HarnessTileUi("antigravity", "Antigravity", null, true, 1),
    HarnessTileUi("opencode", "OpenCode", null, true, 1),
)

/** Pi / Reasonix / DSH (ink and paper tiles) then OpenCode, so its mark is in frame too (selected: Reasonix). */
private val moreLogoTiles = listOf(
    HarnessTileUi("pi", "Pi", null, true, 1),
    HarnessTileUi("reasonix", "Reasonix", null, true, 1),
    HarnessTileUi("dsh", "DSH", null, true, 1),
)

/** No verified mark (an ACP agent): the letter fallback, selected and not; plus unavailable tiles. */
private val letterTiles = listOf(
    HarnessTileUi("kimi", "Kimi", "K", true, 1),
    HarnessTileUi("mistral", "Mistral", "M", true, 2),
    HarnessTileUi("gemini", "Gemini", null, false, 0),
    HarnessTileUi("antigravity", "Antigravity", null, false, 0),
)

enum class StripShot(val id: String, val tiles: List<HarnessTileUi>, val selected: String?) {
    Logos("launcher-strip", logoTiles, "claude"),
    LogosSelectedPaper("launcher-strip-paper", moreLogoTiles + logoTiles.last(), "reasonix"),
    LetterUnavailable("launcher-strip-letter-unavailable", letterTiles, "kimi"),
}

private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.snapStrip(
    shot: StripShot,
    skin: TetherSkin,
    name: String,
    sources: Map<String, MutableInteractionSource> = emptyMap(),
    before: androidx.compose.ui.test.junit4.ComposeContentTestRule.() -> Unit = {},
) {
    mainClock.autoAdvance = false
    setContent {
        TetherTheme(skin.mode) {
            CompositionLocalProvider(LocalReducedMotion provides true, LocalHarnessTileSources provides sources) {
                Box(Modifier.fillMaxWidth().background(LocalTetherTokens.current.mineral).padding(12.dp)) {
                    HarnessStrip(shot.tiles, shot.selected, onSelect = {})
                }
            }
        }
    }
    mainClock.advanceTimeBy(700)
    waitForIdle()
    before()
    mainClock.advanceTimeBy(700)
    waitForIdle()
    onRoot().captureRoboImage("src/test/screenshots/$name/${skin.id}-phone.png", roborazziOptions = exactCompare)
}

/** The strip at the web's phone viewport (412×915 @2.625), both Studio skins. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class HarnessStripScreenshotTest(private val shot: StripShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun strip() = rule.snapStrip(shot, skin, shot.id)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = StripShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/** PLAN §4: 1.3× font scale on a phone. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class HarnessStripFontScaleScreenshotTest(private val shot: StripShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun strip() = rule.snapStrip(shot, skin, "${shot.id}-font-1.3x")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> =
            listOf(StripShot.Logos, StripShot.LetterUnavailable).flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

/** The keyboard-focus ring on the first tile (Claude, selected): all four sides must show, left included. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class HarnessStripFocusScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun focus() {
        // A clickable takes real focus only outside touch mode, which Robolectric does not give: drive the source.
        val source = MutableInteractionSource()
        rule.snapStrip(StripShot.Logos, skin, "launcher-strip-focus", sources = mapOf("claude" to source)) {
            runBlocking { source.emit(FocusInteraction.Focus()) }
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
