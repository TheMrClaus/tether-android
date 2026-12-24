package com.tether.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.protocol.helpers.RestartEngineUi.DryView
import com.tether.app.ui.RestartEngineController.Outcome
import com.tether.app.ui.theme.TetherSkin
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R5 / R7 / R9 / A3: the Restart engine confirm panel in the composer (chat-view.tsx:2737-2766, 3237-3301, 5192-5236). */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class RestartPanelBehaviourTest {
    @get:Rule val rule = createComposeRule()

    private var dry by mutableStateOf<DryView?>(DryView.Ready(RestartEngineUi.Reply()))
    private var request by mutableStateOf(0)
    private var fixture by mutableStateOf(ComposerFixtures.idle)
    private val outcomes = MutableSharedFlow<Outcome>(extraBufferCapacity = 4)
    private val checks = mutableListOf<Boolean>()
    private val commits = mutableListOf<Boolean>()
    private var restored = 0
    private var inputMode: androidx.compose.ui.input.InputModeManager? = null
    private fun keyboard() { rule.runOnUiThread { inputMode!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) } }

    private fun host(protocolRequest: Int = 0, session: com.tether.app.protocol.model.AgentSession = ComposerFixtures.session) {
        request = protocolRequest
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
                Composer(
                    session = session,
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
                    tree = fixture.tree,
                    restart = ComposerRestart(dry, request, { checks += it }, { commits += it; true }, outcomes, { restored++ }),
                )
            }
        }
        frames()
    }

    private fun frames() {
        rule.runOnIdle { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
    }

    private fun open() {
        rule.runOnIdle { request += 1 }
        frames()
    }

    @Test fun aNonceSeenAtMountIsNotARequestAndABumpOpensThePanel() {
        host(protocolRequest = 3)
        keyboard()
        rule.onNodeWithTag(RESTART_PANEL_TAG).assertDoesNotExist()
        open()
        rule.onNodeWithTag(RESTART_PANEL_TAG).assertExists()
        rule.onNodeWithText(RestartEngineUi.RESTART_PANEL_HEADING).assertExists()
        rule.onNodeWithTag(RESTART_CANCEL_TAG).assertIsFocused()
    }

    @Test fun commitIsDisabledWhileCheckingAndSendsOnceTheViewIsReady() {
        dry = DryView.Checking
        host()
        open()
        rule.onNodeWithTag(RESTART_COMMIT_TAG).performClick()
        frames()
        assertTrue("a Checking view sends nothing", commits.isEmpty())
        rule.onNodeWithTag(RESTART_PANEL_TAG).assertExists()
        rule.runOnIdle { dry = DryView.Ready(RestartEngineUi.Reply()) }
        frames()
        rule.onNodeWithTag(RESTART_COMMIT_TAG).performClick()
        frames()
        assertEquals(listOf(false), commits)
        rule.onNodeWithTag(RESTART_PANEL_TAG).assertDoesNotExist()
    }

    /** v194: a restart cancels an unanswered extension prompt (Pi, waiting), and the panel says so. */
    @Test fun theRestartPanelNamesTheExtensionPromptItWouldCancel() {
        host(session = ComposerFixtures.session.copy(provider = "pi", status = "waiting"))
        open()
        rule.onNodeWithText(EXTENSION_PROMPT_CANCEL_LINE, substring = true).assertExists()
    }

    @Test fun onlyAWaitingPiSessionHasAPromptToCancel() {
        assertTrue(cancelsExtensionPrompt(ComposerFixtures.session.copy(provider = "pi", status = "waiting")))
        for (other in listOf("pi" to "ready", "claude" to "waiting")) {
            assertTrue(!cancelsExtensionPrompt(ComposerFixtures.session.copy(provider = other.first, status = other.second)))
        }
        assertTrue(!cancelsExtensionPrompt(null))
    }

    @Test fun cancelAndEscapeCloseAndHandFocusBack() {
        host()
        keyboard()
        open()
        rule.onNodeWithTag(RESTART_CANCEL_TAG).performClick()
        frames()
        rule.onNodeWithTag(RESTART_PANEL_TAG).assertDoesNotExist()
        assertEquals(1, restored)
        open()
        rule.onNodeWithTag(RESTART_PANEL_TAG).performKeyInput { pressKey(Key.Escape) }
        frames()
        rule.onNodeWithTag(RESTART_PANEL_TAG).assertDoesNotExist()
        assertEquals(2, restored)
    }

    @Test fun aTurnRunningOrAnUnknownPreviewLosesWorkAndANeedForceReadsTheStopWords() {
        dry = DryView.Ready(RestartEngineUi.Reply(reason = "turn active", turnActive = true, dryRun = true, counts = RestartEngineUi.Counts(killedBackgroundTasks = 2)))
        host()
        open()
        rule.onNodeWithText(RestartEngineUi.RESTART_COMMIT_FORCE_LABEL).assertExists()
        rule.onNodeWithText("Stops the running turn first", substring = true).assertExists()
    }

    @Test fun aRefusedReplyReopensWithTheLineAndTheForceLabelAndTheNextOpeningStartsClean() {
        host()
        open()
        rule.runOnIdle { outcomes.tryEmit(Outcome.Refused) }
        frames()
        rule.onNodeWithText(RestartEngineUi.RESTART_REFUSAL_LINE).assertExists()
        rule.onNodeWithText(RestartEngineUi.RESTART_COMMIT_FORCE_LABEL).assertExists()
        // A3 (chat-view.tsx:2758-2760): Cancel, reopen from the menu: no refusal line, the plain label.
        rule.onNodeWithTag(RESTART_CANCEL_TAG).performClick()
        frames()
        open()
        rule.onNodeWithText(RestartEngineUi.RESTART_REFUSAL_LINE).assertDoesNotExist()
        rule.onNodeWithText(RestartEngineUi.RESTART_COMMIT_LABEL).assertExists()
    }

    @Test fun commitClearsTheRefusalToo() {
        host()
        open()
        rule.runOnIdle { outcomes.tryEmit(Outcome.Refused) }
        frames()
        rule.onNodeWithTag(RESTART_COMMIT_TAG).performClick()
        frames()
        assertEquals(listOf(true), commits)
        open()
        rule.onNodeWithText(RestartEngineUi.RESTART_REFUSAL_LINE).assertDoesNotExist()
    }

    @Test fun aReCheckThatSaysNotRunningClosesThePanelAndFlashesWhy() {
        host()
        open()
        rule.runOnIdle { dry = DryView.Ready(RestartEngineUi.Reply(reason = "not running", dryRun = true)) }
        frames()
        rule.onNodeWithTag(RESTART_PANEL_TAG).assertDoesNotExist()
        rule.onNodeWithText(RestartEngineUi.RESTART_NOT_RUNNING_FLASH).assertExists()
    }

    @Test fun aFlashOutcomeShowsItsLine() {
        host()
        rule.runOnIdle { outcomes.tryEmit(Outcome.Flash(RestartEngineUi.RESTART_UNSUPPORTED_FLASH)) }
        frames()
        rule.onNodeWithText(RestartEngineUi.RESTART_UNSUPPORTED_FLASH).assertExists()
    }

    @Test fun aChangeInWhatWouldStopSendsOneKeepCheckAfterTheDebounce() {
        fixture = ComposerFixtures.delivery(tools = 0, background = 1)
        host()
        open()
        assertTrue(checks.isEmpty())
        rule.runOnIdle { fixture = ComposerFixtures.delivery(tools = 0, background = 2) }
        rule.runOnIdle { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(100)
        assertTrue("not before the 250 ms debounce", checks.isEmpty())
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
        assertEquals(listOf(true), checks)
    }
}
