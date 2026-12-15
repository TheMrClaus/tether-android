package com.tether.app.ui.chat

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

private val exactSuggestion = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

@Composable
private fun SuggestionComposer(skin: TetherSkin, width: Dp?) {
    ComposerHost(skin, width) {
        Composer(
            session = ComposerFixtures.session.copy(promptSuggestion = JsonPrimitive("Run the tests again and fix the failures in the snapshot suite")),
            projection = ComposerFixtures.idle.projection,
            controls = SessionControlFixtures.claudeIdleControls,
            serverNow = { ComposerFixtures.BUSY_NOW },
            onSend = { _, _ -> true },
            onInterrupt = { com.tether.app.client.InterruptResult.Sent },
            onQueueEdit = { _, _ -> },
            onQueueRemove = {},
            onRequestControls = {},
            liveness = ComposerLiveness.Live,
            serverProtocol = 188,
            tree = ComposerFixtures.idle.tree,
            controlActions = SessionControlFixtures.Recorder().actions(),
        )
    }
}

/** v188: the composer with the tap-to-use suggestion chip, phone (both Studio skins). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PromptSuggestionPhoneScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun composer() {
        rule.mainClock.autoAdvance = false
        rule.setContent { SuggestionComposer(skin, null) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/composer-suggestion/${skin.id}-phone.png", roborazziOptions = exactSuggestion)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}

/** v188: the same on a tablet. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class PromptSuggestionTabletScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun composer() {
        rule.mainClock.autoAdvance = false
        rule.setContent { SuggestionComposer(skin, 720.dp) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/composer-suggestion/${skin.id}-tablet.png", roborazziOptions = exactSuggestion)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
