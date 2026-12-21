package com.tether.app.ui.sidebar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ta-5a1w, dashboard.tsx:1423-1443: j/k step through the live rows, 1-9 pick the Nth pinned workspace. */
class SidebarHotkeyTargetsTest {
    private val ids = listOf("a", "b", "c")

    @Test fun jStepsForwardAndStopsAtTheLastRow() {
        assertEquals("b", SidebarHotkeyTargets.neighbour(ids, "a", forward = true))
        assertEquals("c", SidebarHotkeyTargets.neighbour(ids, "b", forward = true))
        assertEquals("c", SidebarHotkeyTargets.neighbour(ids, "c", forward = true))
    }

    @Test fun kStepsBackAndStopsAtTheFirstRow() {
        assertEquals("b", SidebarHotkeyTargets.neighbour(ids, "c", forward = false))
        assertEquals("a", SidebarHotkeyTargets.neighbour(ids, "a", forward = false))
    }

    @Test fun withNoSelectionBothKeysLandOnTheFirstRow() {
        assertEquals("a", SidebarHotkeyTargets.neighbour(ids, null, forward = true))
        assertEquals("a", SidebarHotkeyTargets.neighbour(ids, null, forward = false))
        assertEquals("a", SidebarHotkeyTargets.neighbour(ids, "gone", forward = true))
    }

    @Test fun noLiveRowsMeansNoTargetSoTheKeyIsNotConsumed() {
        assertNull(SidebarHotkeyTargets.neighbour(emptyList(), "a", forward = true))
    }

    @Test fun digitsPickThePinnedWorkspaceByPosition() {
        val pinned = listOf("/w/one", "/w/two")
        assertEquals("/w/one", SidebarHotkeyTargets.pinnedAt(pinned, 1))
        assertEquals("/w/two", SidebarHotkeyTargets.pinnedAt(pinned, 2))
        assertNull(SidebarHotkeyTargets.pinnedAt(pinned, 3))
    }
}
