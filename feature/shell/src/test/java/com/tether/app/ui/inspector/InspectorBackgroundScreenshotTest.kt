package com.tether.app.ui.inspector

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.helpers.BgStopState
import com.tether.app.ui.chat.BackgroundWorkUi
import com.tether.app.ui.chat.RUN_DONE
import com.tether.app.ui.chat.RUN_RUNNING
import com.tether.app.ui.chat.collectSubagentRuns
import com.tether.app.ui.shell.TelemetrySheet
import com.tether.app.ui.statusline.screenshots.ScreenSize
import com.tether.app.ui.statusline.screenshots.snapBoard
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** R1: the "Background & sub-agents" band with work in it (web 47-inspector-bg-a / 44d-bg-manage-sheet): a shell, a run with its Stop, a done run. */
enum class BgBandShot(val id: String) { Rest("telemetry-bg-band"), Stopping("telemetry-bg-band-stopping"), Failed("telemetry-bg-band-failed"), Stopped("telemetry-bg-band-stopped") }

private fun snapBgBand(rule: androidx.compose.ui.test.junit4.ComposeContentTestRule, shot: BgBandShot, skin: TetherSkin, name: String) {
    val runs = collectSubagentRuns(InspectorBoards.Reference.state.obj).take(2).mapIndexed { i, r ->
        r.copy(status = if (shot == BgBandShot.Stopped) (if (i == 0) com.tether.app.ui.chat.RUN_STOPPED else RUN_DONE) else if (i == 0) RUN_RUNNING else RUN_DONE)
    }
    val shell = shellRow("sh", "npm run dev")
    val stoppable = shellRow("ag", "Maker: ta-895 port", launcherToolId = runs[0].toolId).copy(noun = "Background agent", glyph = com.tether.app.protocol.helpers.BackgroundWorkGlyph.Bot, labelIsCode = false, stopName = "Stop background agent: Maker: ta-895 port", nextWords = "Stops this agent; it will not report back.")
    val rows = if (shot == BgBandShot.Stopped) emptyList() else listOf(shell, stoppable)
    val states = when (shot) {
        BgBandShot.Stopped -> emptyMap()
        BgBandShot.Rest -> emptyMap()
        BgBandShot.Stopping -> mapOf(shell.key to BgStopState(BgStopState.Phase.Stopping, shell.record), stoppable.key to BgStopState(BgStopState.Phase.Stopping, stoppable.record))
        BgBandShot.Failed -> mapOf(shell.key to BgStopState(BgStopState.Phase.Failed, shell.record, "no such process"), stoppable.key to BgStopState(BgStopState.Phase.Failed, stoppable.record, "boom"))
    }
    val model = InspectorBoards.model(InspectorBoards.session(metrics = null)).copy(subagents = subagentsBand(runs, null, emptyMap(), rows))
    rule.snapBoard(name, skin, ScreenSize.Phone, reducedMotion = true) {
        Column(Modifier.width(390.dp).height(560.dp)) {
            TelemetrySheet(onClose = {}, floating = false) {
                Inspector(model, null, onSelectRun = {}, fileDiffs = null, onRequestFileDiff = {}, env = { InspectorBoards.env }, work = BackgroundWorkUi(rows, states) {})
            }
        }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w422dp-h900dp-420dpi")
class InspectorBackgroundPhoneScreenshotTest(private val shot: BgBandShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun band() = snapBgBand(rule, shot, skin, shot.id)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = BgBandShot.entries.flatMap { s -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(s, it) } }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w422dp-h900dp-420dpi", fontScale = 1.3f)
class InspectorBackgroundFontScaleScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun band() = snapBgBand(rule, BgBandShot.Failed, skin, "telemetry-bg-band-font-1.3x")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}
