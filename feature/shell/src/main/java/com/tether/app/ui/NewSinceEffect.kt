package com.tether.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tether.app.protocol.helpers.NewSinceDivider
import com.tether.app.protocol.helpers.NewSinceTracker
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.chat.NewSinceHolder
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.sidebar.SidebarModel

/**
 * dashboard.tsx:495-512, 1455-1513, 2739: keeps the "new since you left" mark of the session on screen in [holder]. A leaf of its
 * own (draws nothing), so a sidebar or preference change recomposes this and not the shell; it lives above the chat slot, so the
 * mark survives a trip to another view, as the dashboard's state does.
 *
 * The web reads the sidebar row before the open wrote its seen stamp; the tracker keeps the row as it stood while it was not open.
 */
@Composable
internal fun NewSinceEffect(vm: TetherViewModel, prefs: UiPrefs, session: AgentSession?, holder: NewSinceHolder) {
    val stored by remember(prefs) { prefs.preferences }.collectAsStateWithLifecycle(initialValue = null)
    val client = vm.client
    val sessions by vm.displaySessions.collectAsStateWithLifecycle()
    val histories by client.historiesByCwd.collectAsStateWithLifecycle()
    val replies by client.ownSeenReplies.collectAsStateWithLifecycle()
    val activeId by vm.activeId.collectAsStateWithLifecycle()
    val pending by vm.pendingSessionId.collectAsStateWithLifecycle()
    val opening by vm.openingHistoryId.collectAsStateWithLifecycle()
    val serverUrl by client.serverUrl.collectAsStateWithLifecycle()
    val origin = com.tether.app.client.serverOrigin(serverUrl)
    val scoped = stored?.forServer(origin) ?: return
    val tracker = remember(origin) { NewSinceTracker() }
    val live = session?.let { NewSinceDivider.LiveLike(!it.handedOffTo.isNullOrEmpty(), it.status, it.lastMessageAt, it.updatedAt) }
    val coldLink = vm.coldLinkSessionId
    val input = remember(coldLink, sessions, histories, scoped.lastSeenSessions, scoped.showEndedSessions, activeId, pending, opening, replies, session?.historyId, live, session?.id) {
        NewSinceTracker.Input(
            openHistoryId = session?.historyId?.takeIf { it.isNotEmpty() } ?: opening,
            activeHistoryId = session?.historyId?.takeIf { it.isNotEmpty() },
            openingHistoryId = opening,
            entries = SidebarModel.newSinceRows(SidebarModel.visibleSessions(sessions, scoped.showEndedSessions), histories, scoped.lastSeenSessions, activeId, opening, pending),
            localMarks = scoped.lastSeenSessions,
            ownReplies = replies,
            selectedLive = live,
            selectedSessionId = session?.id,
            coldLinkSessionId = coldLink,
        )
    }
    LaunchedEffect(tracker, input) {
        tracker.update(input)
        // dashboard.tsx:1472: the first open spends the cold link, for every later tracker too.
        if (input.openHistoryId != null) vm.spendColdLink()
        holder.mark = tracker.markFor(input.activeHistoryId)
    }
}
