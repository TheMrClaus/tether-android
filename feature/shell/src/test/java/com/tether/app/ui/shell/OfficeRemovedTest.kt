package com.tether.app.ui.shell

import androidx.compose.ui.test.ExperimentalTestApi
import com.tether.app.testsupport.runPrefsWrite
import com.tether.app.ui.office.OfficeTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Office is off (owner, 2026-12-26): no door to it, and a stored or saved "office" opens the default view. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1200dp-h1000dp-mdpi")
@OptIn(ExperimentalTestApi::class)
class OfficeRemovedTest : NavigationBase(1200, 1000) {
    private fun officeDrawn() = exists(OfficeTags.Root) || exists(OfficeTags.Loading)
    private fun officeAsked() = client.subscriptions.any { it.filters?.activeWithinMs != null }
    private fun shows(view: TopBarDestination) = exists(ShellTags.nav(view)) && selected(ShellTags.nav(view))

    // Plant: OFFICE_ENABLED = true -> red.
    @Test fun aStoredOfficeOpensTheDefaultViewAndTheBarHasNoOfficeEntry() {
        runPrefsWrite {
            prefs.updatePreferencesFor(null) { it.copy(collapsedWorkspaces = listOf("/w/folded")) }
            prefs.setLastView(null, "office")
        }
        client.serverProtocolVersion.value = 174
        launch()
        rule.waitUntil(5_000) { shows(TopBarDestination.Sessions) }
        rule.waitForIdle()
        assertFalse(exists(ShellTags.nav(TopBarDestination.Office)))
        assertFalse(officeDrawn())
        assertFalse(officeAsked())
    }

    // The menu and the bar draw the same list, so a host that offered the Office still shows no entry.
    @Test fun noListOfEntriesAndNoSavedStateHoldsTheOffice() {
        assertFalse(OfficeSwitch.enabled)
        assertFalse(OfficeSwitch.shown(174))
        assertFalse(BarItem.Office in TopbarActions(onOpenDrawer = {}, onLogout = {}, views = DashboardView.entries.toSet()).barItems)
        assertNull(DashboardView.of("office"))
        assertEquals(DashboardView.Overview, DashboardViews.resolve(false, "office", false, serverProtocol = 174).first)
        val restored = ViewHistory.decode("office=view%3Doffice,overview")
        assertNull("the boot resolves the view again", restored.current)
        assertEquals(listOf(DashboardView.Overview), restored.behind)
        assertEquals(listOf(DashboardView.Overview), ViewHistory.decode("sessions,office=view%3Doffice,overview").behind)
    }
}
