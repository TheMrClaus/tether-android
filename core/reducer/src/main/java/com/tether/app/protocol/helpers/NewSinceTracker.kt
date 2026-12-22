package com.tether.app.protocol.helpers

import com.tether.app.protocol.helpers.NewSinceDivider.ColdOpen
import com.tether.app.protocol.helpers.NewSinceDivider.HistoryLike
import com.tether.app.protocol.helpers.NewSinceDivider.LiveLike
import com.tether.app.protocol.helpers.NewSinceDivider.Mark
import com.tether.app.protocol.helpers.NewSinceDivider.OwnSeenReply
import com.tether.app.protocol.helpers.NewSinceDivider.RowAtOpen

/**
 * dashboard.tsx:495-512, 1458-1513: the lifecycle of the "new since you left" mark. One [update] per change of its inputs runs the
 * web's effects in the web's order: the open capture, the leave clear, the cold open's arrival, then the row-snapshot refresh.
 *
 * Browser-signal mapping: the web reads the row as of the PREVIOUS render (its snapshot ref is refreshed after the capture). Here
 * the sidebar writes the seen stamp at the moment of the open, so the snapshot only ever takes rows that are not open yet: the
 * row as the New pill showed it before the open, which is the same value.
 */
class NewSinceTracker {
    /** One discovered history row: its pill state at this moment, whether it is the open one, and the history it was built from. */
    class Entry(val row: RowAtOpen, val isOpen: Boolean, val history: HistoryLike)

    /** Everything one step reads (the dashboard's state at one render). */
    class Input(
        /** `selectedSession?.historyId ?? openingHistoryId` (dashboard.tsx:1455). */
        val openHistoryId: String?,
        /** The history id of the session on screen (`activeHistoryId`). */
        val activeHistoryId: String?,
        val openingHistoryId: String?,
        val entries: Map<String, Entry>,
        /** This device's seen marks (preferences.lastSeenSessions). */
        val localMarks: Map<String, Long>,
        /** The server's answers to this device's own mark-seen (v182), by historyId. */
        val ownReplies: Map<String, OwnSeenReply>,
        /** The selected live session as the pill reads it, for a cold open (no row yet); null when none is selected. */
        val selectedLive: LiveLike?,
        /** `selectedSession?.id`. */
        val selectedSessionId: String?,
        /** The session the app was launched at by a link (the web's `?session=`, dashboard.tsx:526); null without one. */
        val coldLinkSessionId: String?,
    )

    var since: Mark? = null
        private set
    private var lastOpened: String? = null
    private var cold: ColdOpen? = null
    /** dashboard.tsx:1467-1468 (coldLinkSessionIdRef): the cold link is one-shot, spent by the first open. */
    private var coldArmed = true
    private val snapshots = HashMap<String, RowAtOpen>()

    fun update(input: Input): Mark? {
        val open = input.openHistoryId
        // 1. dashboard.tsx:1464-1473: the capture point, the choke point of every open path.
        if (NewSinceDivider.opened(lastOpened, open) && open != null) {
            lastOpened = open
            val row = snapshots[open]
            val linked = input.coldLinkSessionId != null && input.selectedSessionId == input.coldLinkSessionId
            cold = if (coldArmed && linked && row == null && input.selectedLive != null) NewSinceDivider.coldOpen(open, input.localMarks, input.selectedLive) else null
            coldArmed = false
            since = NewSinceDivider.markAtOpen(row)
        }
        // 2. :1480-1486: leaving the conversation (another one on screen, not mid-resume of this one) drops its divider.
        val keep = since?.historyId
        if (keep != null && input.activeHistoryId != null && input.activeHistoryId != keep && input.openingHistoryId != keep) since = null
        // 3. :1504-1513: the cold open's row arrives.
        val pending = cold
        if (pending != null) {
            val step = NewSinceDivider.coldOpenStep(
                pending, input.localMarks[pending.historyId], input.entries[pending.historyId]?.history, input.ownReplies[pending.historyId],
            )
            cold = step.cold
            if (step.resolved && lastOpened == pending.historyId) since = step.mark
        }
        // 4. :1489-1500: the row snapshot, refreshed after the above (only rows not open yet; see the class note).
        for ((id, entry) in input.entries) if (!entry.isOpen) snapshots[id] = entry.row
        return since
    }

    /** dashboard.tsx:2739: the mark only for the session on screen. */
    fun markFor(activeHistoryId: String?): Mark? = since?.takeIf { it.historyId == activeHistoryId }
}
