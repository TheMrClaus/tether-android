package com.tether.app.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.helpers.NewSinceDivider
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** globals.css:6033-6054 / chat-view.tsx:4562: the divider in a phone transcript, both skins (web capture: captures/new-since/web). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class NewSinceScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private val folded = ChatFixtures.fold(
        *(ChatFixtures.turn("t1", "Can you check the build?", "The build is green on main.", 100L).toList<AgentEvent>() +
            ChatFixtures.turn("t2", "Please also run the unit tests.", "All 128 unit tests pass.", 200L).toList<AgentEvent>() +
            ChatFixtures.turn("t3", "Thanks. Anything left to do?", "Nothing left; the branch is ready to merge.", 300L).toList<AgentEvent>()).toTypedArray(),
    )

    @Test fun divider() {
        rule.mainClock.autoAdvance = false
        val holder = NewSinceHolder().also { it.mark = NewSinceDivider.Mark("h", 150, 300.0) }
        rule.setContent {
            ChatHost(skin) {
                CompositionLocalProvider(LocalNewSince provides holder) {
                    ChatTranscript(
                        projection = folded.projection,
                        tree = folded.tree,
                        showThinking = false,
                        onFetchTurns = { _, _ -> },
                        zone = ChatFixtures.zone,
                        showTimeline = false,
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
        rule.onNodeWithTag(NEW_SINCE_TAG).assertExists()
        rule.onNodeWithContentDescription("New since you left").assertExists()
        rule.onNodeWithTag(WellTag).captureRoboImage(
            "src/test/screenshots/new-since/${skin.id}-phone.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}
