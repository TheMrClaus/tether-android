package com.tether.app.ui.chat

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tether.app.protocol.BackgroundStopTarget
import com.tether.app.protocol.helpers.BackgroundWork
import com.tether.app.protocol.helpers.BackgroundWorkGlyph
import com.tether.app.protocol.helpers.BackgroundWorkRow
import com.tether.app.protocol.helpers.BgStopState
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.obj
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

fun bgRow(id: String, label: String = "npm run dev") = BackgroundWorkRow(
    key = "task:$id", target = BackgroundStopTarget.Task(id), noun = "Background shell", glyph = BackgroundWorkGlyph.Terminal,
    label = label, fullLabel = label, labelIsCode = true, stopName = "Stop background shell: $label",
    nextWords = "Stops this shell; its output so far stays.", record = "r-$id", launcherToolId = null,
)

/** R2 (background-work.tsx:206-245): the phone line, its words, its press, and the gates that hide it. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class BackgroundWorkLineTest {
    @get:Rule val rule = createComposeRule()

    private fun show(work: BackgroundWorkUi, open: Boolean = false, onOpen: () -> Unit = {}) {
        rule.setContent { ComposerHost(TetherSkin.Studio) { BackgroundWorkLine(work, open, onOpen) } }
    }

    @Test fun hiddenWithNoRows() {
        show(BackgroundWorkUi.None)
        rule.onNodeWithTag(BG_LINE_TAG).assertDoesNotExist()
    }

    @Test fun readsTheRunningWordsAndFailedWordsAndManage() {
        show(BackgroundWorkUi(listOf(bgRow("a")), emptyMap()) {})
        rule.onNodeWithText("1 running in background").assertExists()
        rule.onNodeWithTag(BG_LINE_TAG).assertExists(); assertEquals("Manage", BG_LINE_MANAGE)
    }

    @Test fun aFailedRowChangesTheWords() {
        val rows = listOf(bgRow("a"), bgRow("b"))
        show(BackgroundWorkUi(rows, mapOf("task:b" to BgStopState(BgStopState.Phase.Failed, "r-b", "boom"))) {})
        rule.onNodeWithText("2 running · 1 could not be stopped").assertExists()
    }

    @Test fun pressOpensTheBandAndTheStateIsAnnounced() {
        var opened = 0
        show(BackgroundWorkUi(listOf(bgRow("a")), emptyMap()) {}, open = true) { opened++ }
        val node = rule.onNodeWithTag(BG_LINE_TAG)
        assertEquals("Expanded", node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        node.performClick()
        assertEquals(1, opened)
    }
}

/** The host's gates: rows only between turns, never read-only, never below protocol 157. */
class BackgroundWorkGatesTest {
    private val state = JsCodec.parse("""{"backgroundTasks":[{"taskId":"t1","taskType":"local_bash","status":"running","live":true}]}""").obj!!
    private fun session(readOnly: Boolean = false) = AgentSession(id = "s1", provider = "claude", name = "n", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1, readOnly = readOnly)

    @Test fun aLiveShellOnAPersistentClaudeSessionIsARow() {
        assertEquals(1, backgroundRowsOf(session(), state, persistent = true, protocol = 191, runs = emptyList()).size)
    }

    @Test fun readOnlyAndOldServersHaveNoRows() {
        assertTrue(backgroundRowsOf(session(readOnly = true), state, true, 191, emptyList()).isEmpty())
        assertTrue(backgroundRowsOf(session(), state, true, 156, emptyList()).isEmpty())
        assertTrue(backgroundRowsOf(session(), state, true, null, emptyList()).isEmpty())
    }

    @Test fun theVisibleRowsAreNoneWhileATurnRuns() {
        val rows = backgroundRowsOf(session(), state, true, 191, emptyList())
        assertEquals(1, backgroundWorkUi(false, rows, emptyMap()) {}.rows.size)
        assertTrue(backgroundWorkUi(true, rows, emptyMap()) {}.rows.isEmpty())
    }

    @Test fun aTurnRunningHidesTheRows() {
        assertTrue(!backgroundTurnRunning(state))
        assertTrue(backgroundTurnRunning(JsCodec.parse("""{"activeTurnId":"t9"}""").obj))
    }
}
