package com.tether.app.ui.inspector

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.BackgroundStopTarget
import com.tether.app.protocol.helpers.BackgroundWork
import com.tether.app.protocol.helpers.BackgroundWorkGlyph
import com.tether.app.protocol.helpers.BackgroundWorkRow
import com.tether.app.protocol.helpers.BgStopState
import com.tether.app.ui.chat.BackgroundWorkUi
import com.tether.app.ui.chat.RUN_DONE
import com.tether.app.ui.chat.RUN_RUNNING
import com.tether.app.ui.chat.collectSubagentRuns
import com.tether.app.ui.statusline.screenshots.choiceFor
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

internal fun shellRow(id: String, label: String = "npm run dev", launcherToolId: String? = null) = BackgroundWorkRow(
    key = "task:$id", target = BackgroundStopTarget.Task(id), noun = "Background shell", glyph = BackgroundWorkGlyph.Terminal,
    label = label, fullLabel = label, labelIsCode = true, stopName = "Stop background shell: $label",
    nextWords = "Stops this shell; its output so far stays.", record = "r-$id", launcherToolId = launcherToolId,
)

/** R1 model: the band's aside, order and matching (inspector.tsx:442-536, background-band-model.ts). */
class InspectorBackgroundBandModelTest {
    private val runs get() = collectSubagentRuns(InspectorBoards.Reference.state.obj)

    @Test fun aShellAloneShowsTheBandWithNoRuns() {
        val band = subagentsBand(emptyList(), null, emptyMap(), listOf(shellRow("a")))!!
        assertEquals("1 total · 1 running", band.aside)
        assertEquals(1, band.unmatched.size)
        assertNull(subagentsBand(emptyList(), null, emptyMap(), emptyList()))
    }

    @Test fun theAsideCountsStoppedRunsBetweenRunningAndFailed() {
        val one = runs.take(1).map { it.copy(status = com.tether.app.ui.chat.RUN_STOPPED) }
        assertEquals("1 total · 1 stopped", subagentsBand(one, null, emptyMap())!!.aside)
        val two = runs.take(2).mapIndexed { i, r -> r.copy(status = if (i == 0) com.tether.app.ui.chat.RUN_STOPPED else com.tether.app.ui.chat.RUN_ERROR) }
        assertEquals("2 total · 1 stopped · 1 failed", subagentsBand(two, null, emptyMap())!!.aside)
    }

    @Test fun theAsideCountsUnmatchedWorkWithTheRuns() {
        val plain = subagentsBand(runs, null, emptyMap())!!
        val withWork = subagentsBand(runs, null, emptyMap(), listOf(shellRow("a")))!!
        val total = runs.size
        assertTrue(plain.aside.startsWith("$total total"))
        assertTrue(withWork.aside.startsWith("${total + 1} total"))
        assertTrue(withWork.aside.contains("running"))
    }

    @Test fun aTaskMatchesTheLauncherRunOfItsToolAndTheRestIsUnmatchedFirst() {
        val r = runs
        val band = subagentsBand(r, null, emptyMap(), listOf(shellRow("a", launcherToolId = r[2].toolId), shellRow("b")))!!
        assertEquals("task:a", band.rows.single { it.runId == r[2].runId }.stop?.key)
        assertEquals(listOf("task:b"), band.unmatched.map { it.key })
        assertEquals(1, (band.head + band.rest).count { it.stop != null })
    }

    @Test fun runningRunsComeFirstInLaunchOrder() {
        val r = runs.mapIndexed { i, run -> run.copy(status = if (i == 3 || i == 7) RUN_RUNNING else RUN_DONE) }
        val band = subagentsBand(r, null, emptyMap())!!
        assertEquals(listOf(r[3].runId, r[7].runId), band.rows.take(2).map { it.runId })
        assertEquals(r.filterNot { it.status == RUN_RUNNING }.map { it.runId }, band.rows.drop(2).map { it.runId })
    }

    @Test fun focusRescuePicksTheNextThenThePreviousThenNothing() {
        assertEquals("c", rescueTarget(listOf("a", "b", "c"), listOf("a", "c"), "b"))
        assertEquals("a", rescueTarget(listOf("a", "b"), listOf("a"), "b"))
        assertNull(rescueTarget(listOf("a"), emptyList(), "a"))
        assertNull(rescueTarget(listOf("a", "b"), listOf("a", "b"), "b"))
        assertNull(rescueTarget(listOf("a"), listOf("a"), null))
    }
}

/** R1 UI: the Stop key, its press, and the state line. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class InspectorBackgroundBandUiTest {
    @get:Rule val rule = createComposeRule()

    private fun show(rows: List<BackgroundWorkRow>, states: Map<String, BgStopState> = emptyMap(), tap: (BackgroundWorkRow) -> Unit = {}) {
        val model = InspectorBoards.model(InspectorBoards.session(metrics = null)).copy(
            subagents = subagentsBand(emptyList(), null, emptyMap(), rows),
        )
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.Studio)) {
                Column(Modifier.width(380.dp).verticalScroll(rememberScrollState())) {
                    Inspector(model, null, {}, null, {}, env = { InspectorBoards.env }, work = BackgroundWorkUi(rows, states, tap))
                }
            }
        }
    }

    @Test fun aStoppedRunShowsTheStopGlyphNotTheCheck() {
        val runs = collectSubagentRuns(InspectorBoards.Reference.state.obj).take(2).mapIndexed { i, r -> r.copy(status = if (i == 0) com.tether.app.ui.chat.RUN_STOPPED else RUN_DONE) }
        val model = InspectorBoards.model(InspectorBoards.session(metrics = null)).copy(subagents = subagentsBand(runs, null, emptyMap(), emptyList()))
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.Studio)) {
                Column(Modifier.width(380.dp).verticalScroll(rememberScrollState())) {
                    Inspector(model, null, {}, null, {}, env = { InspectorBoards.env }, work = BackgroundWorkUi(emptyList(), emptyMap()) {})
                }
            }
        }
        rule.onAllNodesWithTag("run-glyph-stopped", useUnmergedTree = true).assertCountEquals(1)
        rule.onAllNodesWithTag("run-glyph-done", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test fun theBandIsTitledAndListsTheWorkRowWithItsStopKey() {
        show(listOf(shellRow("a")))
        rule.onNodeWithText("BACKGROUND & SUB-AGENTS").assertExists()
        rule.onAllNodesWithTag(InspectorTags.BgWorkRow).assertCountEquals(1)
        rule.onNodeWithText("npm run dev").assertExists()
        rule.onNodeWithText("Stop").assertExists()
    }

    @Test fun aSecondPressWhileStoppingSendsNothingAndTheStateLineSaysStopping() {
        var model = BackgroundWork.StopModel()
        var sent = 0
        val rows = listOf(shellRow("a"))
        show(rows, tap = { row ->
            model = BackgroundWork.press(model, "s1|1|", row) { sent++; true }
        })
        rule.onNodeWithTag(InspectorTags.BgStop).performClick()
        rule.onNodeWithTag(InspectorTags.BgStop).performClick()
        assertEquals("the frame goes out once", 1, sent)
    }

    @Test fun stoppingAndFailedStatesSpeak() {
        show(listOf(shellRow("a"), shellRow("b", "make")), mapOf(
            "task:a" to BgStopState(BgStopState.Phase.Stopping, "r-a"),
            "task:b" to BgStopState(BgStopState.Phase.Failed, "r-b", "no such process"),
        ))
        rule.onNodeWithText("stopping…").assertExists()
        rule.onNodeWithText("could not be stopped").assertExists()
    }

    @Test fun aPressOnAKeyReportsItsRow() {
        val seen = mutableListOf<String>()
        show(listOf(shellRow("a")), tap = { seen += it.key })
        rule.onNodeWithTag(InspectorTags.BgStop).performClick()
        assertEquals(listOf("task:a"), seen)
    }
}
