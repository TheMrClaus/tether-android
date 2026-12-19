package com.tether.app.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.tether.app.client.ClientIpStatus
import com.tether.app.ui.settings.DevicesFixtures.ORIGIN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D3-08 / D3-09: the Blocked addresses and Recent sign-in activity sections through the semantics tree. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class DevicesAuditBehaviourTest {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private val state = SettingsDialogState(SettingsTab.Devices)
    private val source = RecordingSecuritySource()
    private var seed by mutableStateOf(DevicesFixtures.seed())

    private fun show(s: DevicesSeed) {
        seed = s
        compose.setContent {
            val controller = rememberDevicesController(source, ORIGIN, seed)
            SettingsUnderTest(store.prefs, state, devices = DevicesBinding(controller, now = { DevicesFixtures.NOW }))
        }
        compose.waitUntil(5_000) { state.draft != null }
        compose.waitForIdle()
    }

    private fun tag(t: String): SemanticsNodeInteraction = compose.onNodeWithTag(t, useUnmergedTree = true)
    private fun exists(t: String) = compose.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun text(t: String): String = tag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
    private fun merged(t: String): String = compose.onNodeWithTag(t).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
    private fun texts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            node.children.forEach(::walk)
        }
        compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk)
        return out
    }

    private fun rulesIn(section: String) = compose.onAllNodes(hasTestTag(RowRuleTag) and hasAnyAncestor(hasTestTag(section)), useUnmergedTree = true)

    /** The status lines are `.settings-devices-status`: no rule. Only the empty line keeps its rule. */
    @Test fun theStatusLineDrawsNoRuleAndTheEmptyLineDoes() {
        show(DevicesFixtures.seed())
        assertEquals("Sign-in limits: shared by all visitors", text(DevicesTags.LimitsLine))
        assertEquals("No addresses are blocked.", text(DevicesTags.LockoutsEmpty))
        rulesIn(DevicesTags.Blocked).assertCountEquals(1)
    }

    /** sign-in-security.tsx: only the Checking and clear-notice lines are role=status; the limits line and an activity row are not announced. */
    @Test fun onlyCheckingAndNoticeLinesAreLiveRegionsAndAnActivityRowHasNoDescription() {
        show(DevicesFixtures.seed().copy(lockouts = listOf(DevicesFixtures.BLOCKED), activity = DevicesFixtures.ACTIVITY, clearNotice = "Cleared 198.51.100.7. It can try to sign in again."))
        fun cfg(t: String) = tag(t).fetchSemanticsNode().config
        assertNull(cfg(DevicesTags.LimitsLine).getOrNull(SemanticsProperties.LiveRegion))
        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Polite, cfg(DevicesTags.ClearNotice).getOrNull(SemanticsProperties.LiveRegion))
        assertNull(cfg(DevicesTags.activityRow(0)).getOrNull(SemanticsProperties.ContentDescription))
    }

    @Test fun notLoadedReadsCheckingWithoutARuleToo() {
        show(DevicesSeed(signIn = com.tether.app.client.AppSignIn.SessionCookie, devices = emptyList(), passkeys = DevicesFixtures.PASSKEYS, sessions = emptyList()))
        assertEquals("Sign-in limits: checking…", text(DevicesTags.LimitsLine))
        assertEquals(DevicesCopy.LOCKOUTS_CHECKING, text(DevicesTags.LockoutsChecking))
        assertEquals(DevicesCopy.ACTIVITY_CHECKING, text(DevicesTags.ActivityChecking))
        rulesIn(DevicesTags.Blocked).assertCountEquals(0)
    }

    @Test fun aBlockedRowOffersClearAndSendsTheAddress() {
        show(DevicesFixtures.seed().copy(lockouts = listOf(DevicesFixtures.BLOCKED), clearNotice = "Cleared 198.51.100.7. It can try to sign in again."))
        assertTrue(texts().contains("203.0.113.42"))
        assertTrue(texts().contains("3 offences"))
        assertTrue(texts().any { it.startsWith("Blocked until ") })
        assertEquals("Cleared 198.51.100.7. It can try to sign in again.", text(DevicesTags.ClearNotice))
        val clear = tag(DevicesTags.blockedClear("203.0.113.42"))
        clear.assertDescription("Clear the block on 203.0.113.42")
        clear.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { source.auditNames().contains("clearLockout") }
        assertEquals("203.0.113.42", source.auditCalls.first { it.name == "clearLockout" }.arg)
    }

    @Test fun theNoVisitorAddressWarningIsShownOnlyWithItsStatus() {
        show(DevicesFixtures.seed().copy(clientIp = ClientIpStatus("nginx", "Sign-in limits: shared by all visitors", false, null, ClientIpStatus.WARNING_NO_VISITOR_ADDRESS)))
        assertTrue(exists(ClientIpWarningTags.Box))
    }

    @Test fun noWarningWithoutIt() {
        show(DevicesFixtures.seed())
        assertFalse(exists(ClientIpWarningTags.Box))
    }

    @Test fun activityShowsTenRowsAThenAllAndRefresh() {
        show(DevicesFixtures.seed().copy(activity = DevicesFixtures.ACTIVITY))
        assertTrue(exists(DevicesTags.activityRow(9)))
        assertFalse(exists(DevicesTags.activityRow(10)))
        assertTrue(texts().contains("Show all 14"))
        tag(DevicesTags.ActivityToggle).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(exists(DevicesTags.activityRow(13)))
        assertTrue(texts().contains("Show fewer"))
        assertTrue(texts().contains("Refresh"))
        // A refused row carries the warning glyph; an accepted one does not.
        assertTrue(exists("activity-refused:1"))
        assertFalse(exists("activity-refused:0"))
    }

    @Test fun anActivityRowReadsLikeTheWebs() {
        show(DevicesFixtures.seed().copy(activity = DevicesFixtures.ACTIVITY))
        val all = texts()
        assertTrue(all.contains("Sign-in refused"))
        assertTrue(all.contains("Wrong credentials"))
        assertTrue(all.any { it.contains(" · 4 attempts") })
        assertTrue(all.any { it.contains(" · many addresses") })
        assertTrue(all.any { it.contains(" · Password") })
        assertTrue(all.contains("Address blocked"))
        assertTrue("an unknown method is shown raw", all.any { it.contains(" · odd-method") })
    }

    @Test fun theSectionErrorsAreBothShown() {
        show(DevicesFixtures.seed().copy(lockoutsError = DevicesCopy.LOCKOUTS_FAILED, activityError = DevicesCopy.ACTIVITY_FAILED, clearError = "Couldn't clear 203.0.113.42: nope"))
        assertEquals("Couldn't load blocked addresses.", merged(DevicesTags.LockoutsError))
        assertEquals("Couldn't load sign-in activity.", merged(DevicesTags.ActivityError))
        assertEquals("Couldn't clear 203.0.113.42: nope", merged(DevicesTags.ClearError))
    }

    private fun SemanticsNodeInteraction.assertDescription(expected: String) {
        val d = fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
        assertEquals(expected, d)
    }
}
