package com.tether.app.ui.shell

import com.tether.app.protocol.office.officeEntry
import com.tether.app.protocol.office.officeBackHref
import com.tether.app.protocol.office.officeFromUrl
import com.tether.app.protocol.office.officeWorkspaceEntry
import com.tether.app.protocol.office.officeZoomUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** L8b R2/R3: Office as a destination and a remembered view, and its route carried per ViewHistory entry (dashboard.tsx:212-252, office-view.ts:499-594). */
class OfficeNavigationTest {
    @get:Rule(order = -2) val officeOn = OfficeOn()
    private fun q(href: String) = href.substringAfter('?')

    private val whole = ViewHistory(DashboardView.Overview).navigate(DashboardView.Office)

    @Test fun theBarsOfficeOpensTheWholeOfficeAsOneEntry() {
        assertEquals(DashboardView.Office, whole.current)
        assertEquals(ViewHistory.OFFICE_WHOLE, whole.office)
        assertEquals(listOf(DashboardView.Overview), whole.behind)
    }

    @Test fun theBarsOfficeIsANoOpWhenTheWholeOfficeAlreadyShows() {
        assertSame(whole, whole.openOfficeFromBar())
    }

    @Test fun theBarsOfficeFromAHarnessViewOpensTheWholeOfficeAsANewEntry() {
        val harness = whole.officePush(q(officeEntry("view=office", "claude", "Claude", "k", 2).href))
        val bar = harness.openOfficeFromBar()
        assertEquals(ViewHistory.OFFICE_WHOLE, bar.office)
        assertEquals(harness.office, bar.back().office)
    }

    // Plant: officeReplace pushes -> a zoom grows the history (B-4 b).
    @Test fun aZoomStepReplacesTheEntryAndMakesNoHistory() {
        val zoomed = whole.officeReplace(q(officeZoomUrl(whole.office!!, 3)))
        assertEquals("view=office&zoom=3", zoomed.office)
        assertEquals(whole.behind, zoomed.behind)
        assertEquals(DashboardView.Overview, zoomed.back().current)
    }

    @Test fun thePlateTapReplacesThenPushesAndBackReturnsToTheRoomItCameFrom() {
        val replaced = whole.officeReplace(q(officeFromUrl(whole.office!!, "claude-main")))
        val harness = replaced.officePush(q(officeEntry(replaced.office!!, "claude", "Claude", "claude-main", 1).href))
        assertEquals("view=office&harness=claude&from=claude-main", harness.office)
        val back = harness.officePush(q(officeBackHref(harness.office!!, null)))
        assertEquals("view=office&from=claude-main", back.office)
        assertEquals("view=office&from=claude-main", harness.back().office)
    }

    @Test fun theWorkspacesEntryAndBackSteps() {
        val ws = whole.officeReplace(q(officeFromUrl(whole.office!!, "workspaces"))).officePush(q(officeWorkspaceEntry("view=office&from=workspaces", 3).href))
        assertEquals("view=office&group=workspace", ws.office)
        assertEquals("view=office&from=workspaces", ws.back().office)
        assertEquals(DashboardView.Overview, ws.back().back().current)
    }

    @Test fun theRouteSurvivesTheSavedStateWhateverTheWorkspaceKeyHolds() {
        val h = whole.officeReplace("view=office&group=workspace&ws=${java.net.URLEncoder.encode("/a,b=c %d", "UTF-8")}")
            .navigate(DashboardView.Sessions, "s,1=2")
        assertEquals(h, ViewHistory.decode(h.encode()))
        val back = ViewHistory.decode(h.encode()).back()
        assertEquals("view=office&group=workspace&ws=%2Fa%2Cb%3Dc+%25d", back.office)
        assertNull(back.session)
    }

    @Test fun anOldSavedStringStillReadsWithNoRoute() {
        val h = ViewHistory.decode("sessions=a,overview")
        assertNull(h.office)
        assertEquals(listOf(null), h.behindOffice)
    }

    @Test fun officeIsLastInTheMenuAndAfterAccountsOnTheBar() {
        assertEquals(TopBarDestination.Office, TopBarDestination.entries.last())
        assertEquals(listOf("Overview", "Sessions", "Scheduled", "Usage", "Files", "Accounts", "Office"), BarItem.entries.map { it.name })
        assertEquals(BarItem.Office, BarItem.entries.last()) // the fold takes the last first
    }

    private fun actions(views: Set<DashboardView>) = TopbarActions(
        onOpenDrawer = {}, onLogout = {}, views = views,
    )

    @Test fun officeIsOnTheBarOnlyWhereTheHostShowsIt() {
        assertFalse(BarItem.Office in actions(setOf(DashboardView.Overview)).barItems)
        assertTrue(BarItem.Office in actions(setOf(DashboardView.Overview, DashboardView.Office)).barItems)
    }

    // Plant: remove the rememberedViewKey call -> a stored office restores against 173 / before hello.
    @Test fun aRememberedOfficeFallsThroughUntilTheServerIsAtLeast174() {
        assertEquals(DashboardView.Sessions, DashboardViews.resolve(false, "office", true, serverProtocol = 173).first)
        assertEquals(DashboardView.Overview, DashboardViews.resolve(false, "office", false, serverProtocol = 173).first)
        assertEquals(DashboardView.Overview, DashboardViews.resolve(false, "office", false, serverProtocol = null).first)
        assertEquals(DashboardView.Office, DashboardViews.resolve(false, "office", true, serverProtocol = 174).first)
        assertEquals(DashboardView.Sessions, DashboardViews.resolve(true, "office", true, serverProtocol = 174).first)
    }
}
