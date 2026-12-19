package com.tether.app.ui.chat

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.helpers.BgStopState
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.protocol.helpers.RestartEngineUi.Counts
import com.tether.app.protocol.helpers.RestartEngineUi.DryView
import com.tether.app.ui.theme.TetherSkin
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** R2 / R5: the phone line and the Restart panel states (web 44c-bg-chip, 58-restart-C5/C6, d2-restart). */
enum class BgRestartShot(val id: String) {
    Line("composer-bg-line"),
    LineFailed("composer-bg-line-failed"),
    RestartCalm("composer-restart-calm"),
    RestartItems("composer-restart-items"),
    RestartForce("composer-restart-force"),
    RestartRefused("composer-restart-refused"),
    RestartChecking("composer-restart-checking"),
}

private fun ready(turn: Boolean = false, tasks: Int = 0, agents: Int = 0) =
    DryView.Ready(RestartEngineUi.Reply(reason = if (turn) "turn active" else null, turnActive = turn, dryRun = true, counts = Counts(killedSubagents = agents, killedBackgroundTasks = tasks)))

internal fun ComposeContentTestRule.snapBgRestart(shot: BgRestartShot, skin: TetherSkin, name: String, size: String) {
    mainClock.autoAdvance = false
    val fixture = when (shot) {
        BgRestartShot.RestartForce, BgRestartShot.RestartRefused -> ComposerFixtures.busy
        else -> ComposerFixtures.idle
    }
    // C6 (58-restart-C6): no turn running, plus one running spawned agent ("1 spawned agent keeps running.", restart-engine-ui.ts:163).
    val tree = if (shot == BgRestartShot.RestartItems) fixture.tree.put(
        "spawnedRuns",
        com.tether.app.protocol.tree.JsArr.of(com.tether.app.protocol.tree.JsObj.of("status" to com.tether.app.protocol.tree.JsStr("running"), "origin" to com.tether.app.protocol.tree.JsStr("spawned"))),
    ) else fixture.tree
    val dry: DryView? = when (shot) {
        BgRestartShot.RestartCalm, BgRestartShot.RestartRefused -> ready()
        BgRestartShot.RestartItems -> ready(tasks = 2, agents = 1)
        BgRestartShot.RestartForce -> ready(turn = true)
        BgRestartShot.RestartChecking -> DryView.Checking
        else -> null
    }
    val rows = listOf(bgRow("a"), bgRow("b", "make build"))
    val work = when (shot) {
        BgRestartShot.Line -> BackgroundWorkUi(rows.take(2), emptyMap()) {}
        BgRestartShot.LineFailed -> BackgroundWorkUi(rows, mapOf("task:b" to BgStopState(BgStopState.Phase.Failed, "r-b", "boom"))) {}
        else -> BackgroundWorkUi.None
    }
    val outcomes = MutableSharedFlow<com.tether.app.ui.RestartEngineController.Outcome>(extraBufferCapacity = 2)
    var request by mutableStateOf(0)
    setContent {
        ComposerHost(skin) {
            Composer(
                session = ComposerFixtures.session,
                projection = fixture.projection,
                controls = SessionControlFixtures.claudeIdleControls,
                serverNow = { ComposerFixtures.BUSY_NOW },
                onSend = { _, _ -> true },
                onInterrupt = { com.tether.app.client.InterruptResult.Sent },
                onQueueEdit = { _, _ -> },
                onQueueRemove = {},
                onRequestControls = {},
                liveness = ComposerLiveness.Live,
                serverProtocol = 158,
                persistentSessions = true,
                controlActions = SessionControlFixtures.Recorder().actions(),
                tree = tree,
                backgroundWork = work,
                restart = if (dry != null) ComposerRestart(dry, request, { }, { true }, outcomes) else null,
            )
        }
    }
    mainClock.advanceTimeBy(600)
    waitForIdle()
    if (dry != null) {
        runOnIdle { request += 1 }
        runOnIdle { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        mainClock.advanceTimeBy(600)
        waitForIdle()
        if (shot == BgRestartShot.RestartRefused) {
            runOnIdle { outcomes.tryEmit(com.tether.app.ui.RestartEngineController.Outcome.Refused) }
            mainClock.advanceTimeBy(600)
            waitForIdle()
        }
    }
    onNodeWithTag(ComposerTag).captureRoboImage(
        "src/test/screenshots/$name/${skin.id}-$size.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
    )
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class BackgroundRestartPhoneScreenshotTest(private val shot: BgRestartShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun shot() = rule.snapBgRestart(shot, skin, shot.id, "phone")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = BgRestartShot.entries.filter { true }.flatMap { s -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(s, it) } }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class BackgroundRestartFontScaleScreenshotTest(private val shot: BgRestartShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun shot() = rule.snapBgRestart(shot, skin, "${shot.id}-font-1.3x", "phone")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = listOf(BgRestartShot.Line, BgRestartShot.RestartItems).flatMap { s -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(s, it) } }
    }
}

/** R9: the pinned live row, normal and force, in both skins. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class RestartLiveRowScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun live() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ComposerHost(skin) {
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(androidx.compose.ui.unit.Dp(12f)), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(androidx.compose.ui.unit.Dp(8f))) {
                    RestartLiveRow(false)
                    RestartLiveRow(true)
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage(
            "src/test/screenshots/restart-live-row/${skin.id}-phone.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}
