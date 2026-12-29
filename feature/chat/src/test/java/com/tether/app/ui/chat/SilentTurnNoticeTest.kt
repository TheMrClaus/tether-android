package com.tether.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tether.app.client.Freshness
import com.tether.app.client.InterruptResult
import com.tether.app.client.SessionSync
import com.tether.app.protocol.model.Vocab
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v199 (components/silent-turn-notice.tsx in chat-view.tsx): the quiet notice above the composer of a silent running turn. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SilentTurnNoticeTest {
    @get:Rule val rule = createComposeRule()

    private val interrupts = mutableListOf<String>()
    private var liveness by mutableStateOf(ComposerLiveness.Live)
    private var fixture by mutableStateOf(ComposerFixtures.busy)
    private var session by mutableStateOf(silent(30))

    private fun silent(minutes: Long): AgentSession = ComposerFixtures.session.copy(silentSince = System.currentTimeMillis() - minutes * 60_000L)

    private fun show() {
        rule.setContent {
            ComposerHost(TetherSkin.StudioDark) {
                Composer(
                    session = session,
                    projection = fixture.projection,
                    controls = null,
                    serverNow = { ComposerFixtures.BUSY_NOW },
                    onSend = { _, _ -> true },
                    onInterrupt = { turnId -> interrupts += turnId; InterruptResult.Sent },
                    onQueueEdit = { _, _ -> },
                    onQueueRemove = {},
                    onRequestControls = {},
                    tree = fixture.tree,
                    liveness = liveness,
                )
            }
        }
        rule.waitForIdle()
    }

    private fun gone() = rule.onAllNodesWithTag(SILENT_TURN_TAG).assertCountEquals(0)

    @Test fun itSaysThirtyMinutesThenWholeHoursAsTimePasses() {
        rule.mainClock.autoAdvance = false
        var now = 1_000 * 3_600_000L
        val since = now - 30 * 60_000L
        rule.setContent { ComposerHost(TetherSkin.StudioDark) { SilentTurnNotice(since, onStop = null, wallClock = { now }) } }
        rule.waitForIdle()
        rule.onNodeWithText("No output for 30 minutes").assertExists()
        now += 30 * 60_000L
        rule.mainClock.advanceTimeBy(61_000)
        rule.onNodeWithText("No output for 1 hour").assertExists()
        now += 60 * 60_000L
        rule.mainClock.advanceTimeBy(61_000)
        rule.onNodeWithText("No output for 2 hours").assertExists()
    }

    @Test fun stopIsTheOrdinaryInterrupt() {
        show()
        rule.onNodeWithTag(SILENT_TURN_STOP_TAG).performClick()
        rule.waitForIdle()
        assertEquals(listOf("t1"), interrupts)
    }

    @Test fun itGoesWithTheNextOutput() {
        show()
        rule.onNodeWithTag(SILENT_TURN_TAG).assertExists()
        session = ComposerFixtures.session
        rule.waitForIdle()
        gone()
    }

    @Test fun itGoesWhenTheTurnEnds() {
        show()
        fixture = ComposerFixtures.idle
        rule.waitForIdle()
        gone()
    }

    private fun cancelling(): ChatFixtures.Folded {
        val turn = fixture.projection.turnsById.getValue("t1").copy(status = Vocab.TURN_CANCELLING)
        return fixture.copy(projection = fixture.projection.copy(turnsById = fixture.projection.turnsById + ("t1" to turn)))
    }

    @Test fun aTurnBeingStoppedTakesNoSecondStop() {
        show()
        fixture = cancelling()
        rule.waitForIdle()
        rule.onNodeWithTag(SILENT_TURN_STOP_TAG).assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertEquals(emptyList<String>(), interrupts)
    }

    @Test fun theStopKeyFollowsTheInterruptLock() {
        liveness = ComposerLiveness(interruptLock = "Not connected", stale = null)
        show()
        rule.onNodeWithTag(SILENT_TURN_STOP_TAG).assertIsNotEnabled().performClick()
        rule.waitForIdle()
        assertEquals(emptyList<String>(), interrupts)
    }

    @Test fun aFailedInterruptGivesStopBack() {
        liveness = ComposerLiveness(interruptLock = null, stale = null, failedInterruptTurn = "t1")
        show()
        fixture = cancelling()
        rule.waitForIdle()
        rule.onNodeWithTag(SILENT_TURN_STOP_TAG).assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(listOf("t1"), interrupts)
    }

    @Test fun aLockedStopSaysWhy() {
        liveness = ComposerLiveness(interruptLock = "Not connected", stale = null)
        show()
        rule.onNodeWithTag(SILENT_TURN_STOP_TAG).assertContentDescriptionEquals("Stop the current turn, unavailable: Not connected")
    }

    @Test fun aSavedCopySaysNothing() {
        liveness = ComposerLiveness(interruptLock = null, stale = SessionSync(Freshness.Saved, 1L))
        show()
        gone()
    }

    @Test fun aPhoneClockSomeMinutesBehindStillSaysThirtyMinutes() {
        session = silent(-7)
        show()
        rule.onNodeWithText("No output for 30 minutes").assertExists()
    }

    @Test fun inPortuguese() = I18n.use(I18n.PT_BR) {
        show()
        rule.onNodeWithText("Sem saída há 30 minutos").assertExists()
        Unit
    }
}
