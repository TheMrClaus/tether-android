package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tether.app.protocol.StopProgram
import com.tether.app.protocol.StopProgramId
import com.tether.app.protocol.helpers.StopProgramsUi
import com.tether.app.protocol.helpers.StopProgramsUi.Turn
import com.tether.app.protocol.helpers.StopProgramsUi.View
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W122 DMN-4A: every state of the stop-programs confirm on a phone (the docked sheet), both Studio skins, mirroring the web captures
 * (receipts/w122-dmn-4-captures 02-17): list with a running turn, list, turn started, stopping, done, empty, checking, long list
 * ("…and N more"), no reply, partial, error, refused (owner), refused (the server can't list programs: the web's 14-unavailable),
 * custom-launch empty, busy, stop failed.
 */
enum class StopProgramsShot(val id: String) {
    ListTurn("list-turn"), List("list"), TurnStarted("turn-started"), Stopping("stopping"), Done("done"), Empty("empty"),
    Checking("checking"), LongList("long-list"), NoReply("no-reply"), Partial("partial"), Error("error"), Refused("refused-owner"),
    RefusedUnavailable("refused-unavailable"), EmptyCustomLaunch("empty-custom-launch"), Busy("busy"), StopFailed("stop-failed"),
}

object StopProgramsFixtures {
    const val NAME = "parser-rewrite"
    const val NOW = 1_700_007_200_000L

    val programs = listOf(
        StopProgram(48213, "123456", startedAt = 1_700_000_000_000L, command = "npm run dev -- --port 3000"),
        StopProgram(
            48214, "123457", startedAt = 1_700_005_400_000L,
            command = "python3 -m http.server 8000 --bind 127.0.0.1 --directory /home/user/projects/site/public/build/output/static",
        ),
        StopProgram(48220, "123460", command = "tail -f /var/tmp/build.log"),
    )

    private val many = (0 until 8).map { StopProgram(49000L + it, "2000$it", startedAt = 1_700_000_000_000L + it * 60_000L, command = "node worker.js --shard $it") }

    fun view(shot: StopProgramsShot): View = when (shot) {
        StopProgramsShot.ListTurn -> View.Listed(programs, emptyList(), programs.size, engineWarm = true, turn = Turn.Running)
        StopProgramsShot.List -> View.Listed(programs, emptyList(), programs.size, engineWarm = true, turn = Turn.None)
        StopProgramsShot.TurnStarted -> View.Listed(programs, emptyList(), programs.size, engineWarm = true, turn = Turn.Started)
        StopProgramsShot.Stopping -> View.Stopping(programs, emptyList(), programs.size, engineWarm = true, turn = Turn.None)
        StopProgramsShot.Done -> View.Done(stopped = 3, engineWarm = true, newSince = 1)
        StopProgramsShot.Empty -> View.Empty(engineWarm = false, customLaunch = false)
        StopProgramsShot.Checking -> View.Checking
        StopProgramsShot.LongList -> View.Listed(many, (0 until 100).map { StopProgramId(50000L + it, "3000$it") }, 108, engineWarm = false, turn = Turn.None)
        StopProgramsShot.NoReply -> View.NoReply
        StopProgramsShot.Partial -> View.Partial(stopped = 2, total = 3, stillRunning = listOf(programs[1].copy(failReason = "timeout")), newSince = 0)
        StopProgramsShot.Error -> View.Error(StopProgramsUi.ERROR_BODY)
        StopProgramsShot.Refused -> View.Refused(StopProgramsUi.REFUSED_OWNER)
        StopProgramsShot.RefusedUnavailable -> View.Refused(StopProgramsUi.UNAVAILABLE)
        StopProgramsShot.EmptyCustomLaunch -> View.Empty(engineWarm = false, customLaunch = true)
        StopProgramsShot.Busy -> View.Busy
        StopProgramsShot.StopFailed -> View.StopFailed(StopProgramsUi.STOP_FAILED_BODY)
    }
}

private val exact = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

private fun AndroidComposeTestRule<*, ComponentActivity>.snapStopPrograms(shot: StopProgramsShot, skin: TetherSkin) {
    mainClock.autoAdvance = false
    setContent {
        ComposerHost(skin) {
            StopProgramsSheet(
                view = StopProgramsFixtures.view(shot),
                name = StopProgramsFixtures.NAME,
                restartAvailable = true,
                identity = "s1" to 1,
                now = StopProgramsFixtures.NOW,
                onCommit = {},
                onCheck = {},
                onClose = {},
            )
        }
    }
    mainClock.advanceTimeBy(16); waitForIdle()
    mainClock.advanceTimeBy(700); waitForIdle()
    if (shot == StopProgramsShot.LongList) {
        // The well is capped at 40% of the window: scroll it to its very end, where a user's fling rests, so the last row ("…and 100
        // more") shows with its own padding and the well's below it. The web's r3-09 capture is the unscrolled well and does not show
        // that row; the bar for the bottom is its CSS (globals.css:11446-11472, the DD long-list note in receipts/w122-and122.md).
        // The node fetch must run with the clock advancing: with autoAdvance off it never went idle (an OOM in ShadowTrace, R5).
        mainClock.autoAdvance = true
        onNodeWithTag(StopProgramsTags.More).assertTextEquals(StopProgramsUi.moreRow(100))
        val list = onNodeWithTag(StopProgramsTags.List)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        waitForIdle()
        val range = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue("the well scrolls", range.maxValue() > 0f)
        assertEquals("the well rests at its end", range.maxValue(), range.value(), 0f)
    }
    captureScreenRoboImage("src/test/screenshots/stop-programs-${shot.id}/${skin.id}-phone.png", roborazziOptions = exact)
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class StopProgramsSheetPhoneScreenshotTest(private val shot: StopProgramsShot, private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun sheet() = rule.snapStopPrograms(shot, skin)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = StopProgramsShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}
