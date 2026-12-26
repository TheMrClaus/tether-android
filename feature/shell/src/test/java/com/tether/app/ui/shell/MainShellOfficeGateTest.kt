package com.tether.app.ui.shell

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.tether.app.testsupport.runPrefsWrite
import com.tether.app.ui.office.OfficeTags
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * L8b R2 (judge #4; lib/dashboard-view.ts:46-58): the Office is a remembered view that an older server (protocol below 174) or an unknown protocol never shows
 * or subscribes to; it falls through as normalizeView(null) does (an existing install -> Sessions, else Overview).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h1000dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class MainShellOfficeGateTest : NavigationBase(1200, 1000) {
    @get:Rule(order = -2) val officeOn = OfficeOn()
    private fun officeAsked() = client.subscriptions.any { it.filters?.activeWithinMs != null }
    private fun officeNav() = exists(ShellTags.nav(TopBarDestination.Office))
    private fun shows(view: TopBarDestination) = exists(ShellTags.nav(view)) && selected(ShellTags.nav(view))
    /** An install that already kept preferences (so the fallback is Sessions); [existing] false = a fresh one (Overview). */
    private fun remember(view: String, existing: Boolean = true) = runPrefsWrite {
        if (existing) prefs.updatePreferencesFor(null) { it.copy(collapsedWorkspaces = listOf("/w/folded")) }
        prefs.setLastView(null, view)
    }

    // Plant: the boot skips the protocol wait (protocol passed as 174, or null straight through) -> red.
    @Test fun aRememberedOfficeWaitsForTheProtocolBeforeShowingOrSubscribing() {
        remember("office")
        client.serverProtocolVersion.value = null
        rule.mainClock.autoAdvance = false
        launch()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        assertFalse("no Office while the protocol is unknown", exists(OfficeTags.Root) || exists(OfficeTags.Loading))
        assertTrue("no view chosen yet", TopBarDestination.entries.none { exists(ShellTags.nav(it)) && selected(ShellTags.nav(it)) })
        assertFalse(officeAsked())
        rule.mainClock.autoAdvance = true
        rule.runOnIdle { client.serverProtocolVersion.value = 174 }
        rule.waitUntil(5_000) { shows(TopBarDestination.Office) }
        rule.waitUntil(5_000) { officeAsked() }
    }

    // Plant: the boot resolves with a fixed 174 (or Office is drawn whatever the protocol) -> an Office subscription goes out -> red.
    @Test fun anUnknownOrOlderProtocolSendsNoOfficeSubscription() {
        remember("office")
        client.serverProtocolVersion.value = null
        launch()
        rule.waitForIdle()
        assertFalse(officeAsked())
        rule.runOnIdle { client.serverProtocolVersion.value = 173 }
        rule.waitUntil(10_000) { shows(TopBarDestination.Sessions) }
        rule.waitForIdle()
        assertFalse("Office was never asked for", officeAsked())
        assertFalse(officeNav())
    }

    // Plant: the fallback ignores hasExistingPreferences (always Sessions) -> red.
    @Test fun aFreshInstallFallsThroughToTheOverviewNotSessions() {
        remember("office", existing = false)
        client.serverProtocolVersion.value = 173
        launch()
        onOverview()
        assertTrue(shows(TopBarDestination.Overview))
        assertFalse(officeAsked())
    }

    // Plant: MainShell's reconnect effect `if (false)` (stays on Office), or it wipes the stack (Back no longer reaches the Overview) -> red.
    @Test fun aReconnectTo173WhileOnOfficeFallsThroughToSessionsAndKeepsTheBackStack() {
        remember("overview")
        client.serverProtocolVersion.value = 174
        launch()
        onOverview()
        rule.onNodeWithTag(ShellTags.nav(TopBarDestination.Office)).performClick()
        rule.waitUntil(5_000) { shows(TopBarDestination.Office) }
        rule.waitUntil(5_000) { officeAsked() }
        rule.runOnIdle { client.serverProtocolVersion.value = 173 }
        rule.waitUntil(10_000) { shows(TopBarDestination.Sessions) }
        assertFalse(officeNav())
        back()
        onOverview()
        assertTrue("Back reaches the entry that was behind the Office", shows(TopBarDestination.Overview))
    }

    // Plant: the bar's views set holds Office whatever the protocol (the `takeIf { officeSupported }` removed) -> red.
    @Test fun theOfficeEntryIsHiddenAt173AndShownAt174() {
        remember("overview")
        client.serverProtocolVersion.value = 173
        launch()
        onOverview()
        assertFalse(officeNav())
        rule.runOnIdle { client.serverProtocolVersion.value = 174 }
        rule.waitUntil(5_000) { officeNav() }
        rule.runOnIdle { client.serverProtocolVersion.value = null }
        rule.waitUntil(5_000) { !officeNav() }
    }

    // ta-ws0p (l8b-ui verify F5). Plant: MainShell composes the Office for `officeOpen` alone (the `&& !officeBlocked` removed) -> Back onto
    // the older Office entry at 173 asks the server for the Office feed once before the fallback replaces the entry -> red.
    @Test fun backOntoAnOlderOfficeEntryAt173SendsNoOfficeSubscription() {
        remember("overview")
        client.serverProtocolVersion.value = 174
        launch()
        onOverview()
        rule.onNodeWithTag(ShellTags.nav(TopBarDestination.Office)).performClick()
        rule.waitUntil(5_000) { shows(TopBarDestination.Office) }
        rule.waitUntil(5_000) { officeAsked() }
        rule.onNodeWithTag(ShellTags.nav(TopBarDestination.Scheduled)).performClick()
        rule.waitUntil(5_000) { shows(TopBarDestination.Scheduled) }
        rule.runOnIdle { client.serverProtocolVersion.value = 173 }
        rule.waitForIdle()
        val before = client.subscriptions.count { it.filters?.activeWithinMs != null }
        back()
        rule.waitUntil(10_000) { shows(TopBarDestination.Sessions) }
        rule.waitForIdle()
        assertTrue("the fallback ran", shows(TopBarDestination.Sessions))
        assertTrue("Back onto the Office entry asked for the Office feed once", client.subscriptions.count { it.filters?.activeWithinMs != null } == before)
    }
}
