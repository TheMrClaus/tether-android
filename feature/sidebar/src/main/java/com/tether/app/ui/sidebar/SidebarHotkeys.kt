package com.tether.app.ui.sidebar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.TetherPreferences
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.prefs.launchPreferenceWrite

/** What the hardware keys j/k and 1-9 reach in the session rail (dashboard.tsx:1403-1445). */
class SidebarHotkeyActions(
    /** j (forward) / k: select the neighbouring live session; false when the rail lists none (nothing is consumed). */
    val step: (forward: Boolean) -> Boolean,
    /** 1-9: the Nth pinned workspace becomes current and unfolds; false when there is no Nth one. */
    val workspace: (digit: Int) -> Boolean,
)

/** The pure choices behind [SidebarHotkeyActions] (dashboard.tsx:1423-1443). */
object SidebarHotkeyTargets {
    /** `sidebarSessions.filter((entry) => entry.live)`: the live rows in the rail's own order. */
    fun liveIds(rows: List<SidebarEntry>): List<String> = rows.mapNotNull { it.live?.id }

    /** j: `min(index + 1, last)`, k: `max(index - 1, 0)`; an unlisted [activeId] has index -1. Null: no live rows. */
    fun neighbour(ids: List<String>, activeId: String?, forward: Boolean): String? {
        if (ids.isEmpty()) return null
        val index = ids.indexOf(activeId)
        return ids[if (forward) minOf(index + 1, ids.lastIndex) else maxOf(index - 1, 0)]
    }

    /** `pinnedProjects[Number(event.key) - 1]`. */
    fun pinnedAt(pinned: List<String>, digit: Int): String? = pinned.getOrNull(digit - 1)
}

/**
 * The rail's state read at the moment of the key (the web reads it in the same handler), so the shell does not
 * recompose on every history or order frame. Built like [com.tether.app.ui.SessionDrawer]'s own rows.
 */
@Composable
fun rememberSidebarHotkeys(
    vm: TetherViewModel,
    prefs: UiPrefs,
    preferences: TetherPreferences,
    sessions: List<AgentSession>,
    workspaceRoot: String?,
    selectedId: String?,
    onSelect: (String) -> Unit,
): SidebarHotkeyActions {
    val scope = rememberCoroutineScope()
    val latestPrefs by rememberUpdatedState(preferences)
    val latestSessions by rememberUpdatedState(sessions)
    val latestRoot by rememberUpdatedState(workspaceRoot)
    val latestSelected by rememberUpdatedState(selectedId)
    val latestSelect by rememberUpdatedState(onSelect)
    val controller = remember(vm, prefs) {
        SidebarController(
            client = vm.client,
            readPreferences = { latestPrefs },
            updatePreferences = { transform -> scope.launchPreferenceWrite { prefs.updatePreferencesFor(com.tether.app.client.serverOrigin(vm.client.serverUrl.value), transform) } },
            selectWorkspace = vm::selectWorkspace,
        )
    }
    return remember(vm, controller) {
        fun current() = controller.currentWorkspace(vm.currentWorkspace.value, latestPrefs, latestRoot)
        fun pinned() = controller.pinnedWorkspaces(vm.client.serverSettings.value, latestPrefs)
        SidebarHotkeyActions(
            step = step@{ forward ->
                val workspaces = SidebarModel.sidebarWorkspaces(pinned(), current())
                val rows = SidebarModel.sidebarSessions(
                    visible = SidebarModel.visibleSessions(latestSessions, latestPrefs.showEndedSessions),
                    historiesByCwd = vm.client.historiesByCwd.value,
                    workspaces = workspaces,
                    lastSeen = latestPrefs.lastSeenSessions,
                    sessionOrders = vm.client.sessionOrders.value,
                    sort = latestPrefs.sidebarSort,
                    activeId = vm.activeId.value,
                    openingHistoryId = vm.openingHistoryId.value,
                    collator = sidebarCollator(),
                    pendingSessionId = vm.pendingSessionId.value,
                    all = latestSessions,
                )
                val next = SidebarHotkeyTargets.neighbour(SidebarHotkeyTargets.liveIds(rows), latestSelected, forward) ?: return@step false
                latestSelect(next)
                true
            },
            workspace = workspace@{ digit ->
                val project = SidebarHotkeyTargets.pinnedAt(pinned(), digit) ?: return@workspace false
                val current = current()
                controller.switchProject(project, SidebarModel.sidebarWorkspaces(pinned(), current), current)
                true
            },
        )
    }
}

/** When the rail draws its `<kbd>` key hints (studio.css:1581-1591, 1656-1659; the phone drawer draws none: web capture 03b-drawer-sessions.png). */
object SidebarKbd {
    /** `@container rail (min-width: 20rem)`: the New session chip returns only when it fits (a rail widened to 22rem). */
    const val NEW_SESSION_MIN_CONTENT_DP = 320f

    fun newSessionChipShown(railContentDp: Float): Boolean = railContentDp >= NEW_SESSION_MIN_CONTENT_DP

    /** `.workspace-block-toggle kbd`: a pinned block's 1-9 (`index < 9 && pinned`), on the rail only, while hovered or focused. */
    fun workspaceDigitShown(rail: Boolean, index: Int, pinned: Boolean, hovered: Boolean, focused: Boolean): Boolean =
        rail && index < 9 && pinned && (hovered || focused)
}
