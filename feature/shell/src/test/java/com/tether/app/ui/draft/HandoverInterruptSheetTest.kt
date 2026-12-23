package com.tether.app.ui.draft

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.reduce.ev
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.ui.MainShell
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.TetherTheme
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-dznd through MainShell at a phone: "Interrupt and hand over" is on the handover sheet only while the SOURCE's turn
 * runs and no request is pending, on a server whose "Interrupt and send" takes the handover row (>= 193); the phone, with no Cancel, keeps it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class HandoverInterruptSheetTest {
    private val tmp = TemporaryFolder()
    private val rule = createComposeRule()
    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(rule)

    private val job = Job()
    private val prefs: UiPrefs by lazy {
        UiPrefs.on(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(tmp.root, "ui.preferences_pb") })
    }
    private val window = object : WindowInfo {
        override val isWindowFocused: Boolean get() = true
        override val containerSize: IntSize get() = IntSize(1024, 2216)
    }
    private val client = DraftTestClient()
    private val vm by lazy { TetherViewModel(client) }

    private val session = AgentSession(id = "s1", provider = "claude", name = "leads", cwd = "/srv/ws/parity-app", status = "active", startedAt = 1, updatedAt = 1)
    private val running = foldTree(
        freshTree(),
        ev("turn_started", "t1", ts = 1) { put("idempotencyKey", "k1") },
        ev("user_message_accepted", "t1", ts = 1) { put("text", "Keep going.") },
    )

    @After fun closeStore() = runBlocking { job.cancel() }

    private fun openSheet(turnRunning: Boolean, protocol: Int = 193) {
        client.serverProtocolVersion.value = protocol
        client.inner.show(session, if (turnRunning) running else freshTree())
        client.sessions.value = listOf(session)
        rule.setContent { TetherTheme { CompositionLocalProvider(LocalWindowInfo provides window) { MainShell(vm, prefs) } } }
        rule.waitForIdle()
        rule.runOnUiThread { vm.selectSession("s1"); check(vm.openHandoverDraft("s1")) }
        rule.waitUntil(5_000) { exists(DraftComposerTags.HandoverCta) }
        rule.waitForIdle()
    }

    private fun exists(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test fun aRunningTurnOffersIt() {
        openSheet(turnRunning = true)
        assertEquals(true, exists(DraftComposerTags.HandoverInterrupt))
    }

    @Test fun anIdleSourceDoesNot() {
        openSheet(turnRunning = false)
        assertEquals(false, exists(DraftComposerTags.HandoverInterrupt))
    }

    @Test fun aServerWithoutInterruptAndSendDoesNot() {
        openSheet(turnRunning = true, protocol = 192)
        assertEquals(false, exists(DraftComposerTags.HandoverInterrupt))
    }

    @Test fun thePressSendsTheRequestHidesItselfWhilePendingAndStopsTheTurnOnceTheRowWaits() {
        openSheet(turnRunning = true)
        // The key is in the sheet's fixed foot (nothing to scroll): it must be on screen as the sheet opens.
        rule.onNodeWithTag(DraftComposerTags.HandoverInterrupt).assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(listOf("s1"), client.handoverRequests.map { it.first })
        assertEquals(false, exists(DraftComposerTags.HandoverInterrupt))
        assertEquals(emptyList<String>(), client.inner.interruptCalls.toList())
        rule.runOnUiThread {
            val projections = client.inner.projections.value
            val row = com.tether.app.protocol.model.QueuedMessage(
                "q1", "hand over", origin = kotlinx.serialization.json.JsonPrimitive("system"),
                noticeKind = kotlinx.serialization.json.JsonPrimitive("handover-request"),
            )
            client.inner.projections.value = projections + ("s1" to projections.getValue("s1").copy(queuedMessages = listOf(row)))
        }
        rule.waitUntil(5_000) { client.inner.interruptCalls.isNotEmpty() }
        assertEquals(listOf("s1@${DraftFixtures.ORIGIN}#t1"), client.inner.interruptCalls.toList())
    }
}
