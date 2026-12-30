package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import com.tether.app.client.ControlResult
import com.tether.app.client.SessionControl
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.SessionCommandOption
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W129 (tth-7yrb): the "/" list from the server's rows, as on the web. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SlashComposerBehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val sends = mutableListOf<String>()
    private val controlsRec = SessionControlFixtures.Recorder()
    private val runRec = CommandFixtures.Recorder()
    private val reason = "This command only works in the harness's own terminal screen."

    private fun controls(vararg commands: SessionCommandOption) =
        ServerMessage.SessionControls("sess-0001", emptyList(), commands.toList(), model = null)

    private val greet = SessionCommandOption("greet", "Say hello", null, null, true)
    private val panel = SessionCommandOption("panel", "A panel", null, null, false, "slash_terminal_only")

    private fun show(
        start: ChatFixtures.Folded = ComposerFixtures.idle,
        session: AgentSession = ComposerFixtures.session,
        controls: ServerMessage.SessionControls? = controls(greet, panel),
        codex: Boolean = false,
        agents: Boolean = false,
    ) {
        rule.setContent {
            ComposerHost(TetherSkin.StudioDark) {
                Composer(
                    session = session,
                    projection = start.projection,
                    controls = controls,
                    serverNow = { ComposerFixtures.BUSY_NOW },
                    onSend = { text, _ -> sends += text; true },
                    onInterrupt = { com.tether.app.client.InterruptResult.Sent },
                    onQueueEdit = { _, _ -> },
                    onQueueRemove = {},
                    onRequestControls = {},
                    liveness = ComposerLiveness.Live,
                    tree = start.tree,
                    controlActions = controlsRec.actions(codex = if (codex) SessionControlFixtures.codexState else null),
                    runActions = runRec.actions(commandMode = true, agents = if (agents) CommandFixtures.catalog else emptyList()),
                )
            }
        }
        rule.waitForIdle()
    }

    private fun input() = rule.onNodeWithContentDescription("Message the agent")
    private fun inputText(): String = input().fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    private fun type(text: String) {
        input().performTextReplacement(text)
        rule.waitForIdle()
    }

    private fun enter() {
        input().performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
    }

    @Test
    fun theListOpensAndFiltersWhileTheAgentWorks() {
        show(ComposerFixtures.busy)
        input().performTextInput("/")
        rule.waitForIdle()
        rule.onNodeWithTag("composer-slash-menu").assertExists()
        type("/gr")
        rule.onNodeWithContentDescription("/greet, Say hello, Tether").assertExists()
        rule.onAllNodesWithTag("composer-slash-menu").assertCountEquals(1)
        enter()
        assertEquals("/greet ", inputText())
    }

    @Test
    fun aCommandThatCannotRunSaysWhyAndKeepsTheText() {
        show()
        type("/pan")
        rule.onNodeWithContentDescription("/panel, $reason").performClick()
        rule.waitForIdle()
        assertEquals("/pan", inputText())
        rule.onNodeWithText(reason).assertExists()
        type("/panel")
        // The open list takes the first Enter (the same refusal); Send with the list closed is refused too.
        enter()
        assertEquals("/panel", inputText())
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
        assertEquals("/panel", inputText())
        assertEquals(emptyList<String>(), sends)
    }

    @Test
    fun aPathAndACommandWithWordsAreSentAsTyped() {
        show()
        type("/home/me/notes.txt")
        enter()
        type("/panel is broken, why?")
        enter()
        assertEquals(listOf("/home/me/notes.txt", "/panel is broken, why?"), sends)
    }

    private fun send() {
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
    }

    @Test
    fun aLeadingSpaceIsSentAsTypedByEnterAndSend() {
        show(controls = controls(greet, panel, SessionCommandOption("goal", "Set a goal", null, null, true)))
        type(" /panel")
        enter()
        type(" /goal x  ")
        send()
        assertEquals(listOf(" /panel", " /goal x"), sends)
        assertEquals("", inputText())
    }

    @Test
    fun aLeadingSpaceIsKeptOnTheQueueWhileTheAgentWorks() {
        show(ComposerFixtures.busy)
        type(" /panel")
        enter()
        assertEquals(listOf(" /panel"), sends)
    }

    @Test
    fun aDelegationIsNotReadAsACommand() {
        show(agents = true)
        input().performTextInput("@cla")
        rule.waitForIdle()
        enter()
        input().performTextInput("/panel")
        rule.waitForIdle()
        // The first Enter belongs to the open "/" list; Send goes to the delegate.
        send()
        assertEquals(listOf("/panel"), runRec.delegations.map { it.first })
    }

    @Test
    fun codexCommandsThatDoNotGoOutKeepTheText() {
        controlsRec.result = ControlResult.NotConnected
        show(session = SessionControlFixtures.codex, controls = controls(), codex = true)
        type("/compact")
        enter()
        send()
        // The first Enter completed the name.
        assertEquals("/compact ", inputText())
        val id = SessionControlFixtures.codexState.snapshot!!.models.items.first().id
        type("/model $id")
        send()
        assertEquals("/model $id", inputText())
        assertEquals(emptyList<String>(), sends)
    }

    @Test
    fun aQueuedEditKeepsItsLeadingSpace() {
        assertEquals(QueueCommit.Save(" /panel"), queueCommit(" /panel  ", "old"))
        assertEquals(QueueCommit.Nothing, queueCommit(" /panel", " /panel"))
        assertEquals(QueueCommit.Remove, queueCommit("   ", "old"))
    }

    @Test
    fun codexListsTheServersRows() {
        val compact = SessionCommandOption("compact", "Compact the chat", null, null, true)
        show(session = SessionControlFixtures.codex, controls = controls(compact, greet), codex = true)
        type("/")
        rule.onNodeWithContentDescription("/greet, Say hello, Tether").assertExists()
        type("/compact")
        enter()
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
        // The server lists `compact`, so it is the server's to run.
        assertEquals(listOf("/compact"), sends)
        assertEquals(emptyList<SessionControl>(), controlsRec.sent)
    }

    @Test
    fun codexOnAnOlderServerKeepsItsOwnCompact() {
        val model = SessionCommandOption("model", "Switch the model for this session", "[model]", null, true)
        show(session = SessionControlFixtures.codex, controls = controls(model), codex = true)
        type("/")
        rule.onNodeWithContentDescription("/compact, Summarize conversation to prevent hitting the context limit, Tether").assertExists()
        rule.onNodeWithContentDescription("/model [model], Switch the model for this session, Tether").assertDoesNotExist()
        rule.onAllNodesWithTag("composer-slash-menu").assertCountEquals(1)
        type("/compact")
        enter()
        rule.onNodeWithContentDescription("Send message").performClick()
        rule.waitForIdle()
        assertEquals(listOf<SessionControl>(SessionControl.CodexCompaction("catalog-3")), controlsRec.sent)
        assertEquals(emptyList<String>(), sends)
    }

    @Test
    fun aDroppedQueuedCommandReadsAsATetherLine() {
        val notice = JsObj.of(
            "noticeId" to JsStr("slash:q1"), "level" to JsStr("warning"), "code" to JsStr("slash_terminal_only_queued"),
            "message" to JsStr("server words"), "params" to JsObj.of("name" to JsStr("panel")),
        )
        val view = providerNotices(JsArr.of(notice), "Claude").single()
        assertEquals("Tether", view.heading)
        assertEquals("/panel was not sent: it only works in the harness's own terminal screen.", view.message)
    }
}
