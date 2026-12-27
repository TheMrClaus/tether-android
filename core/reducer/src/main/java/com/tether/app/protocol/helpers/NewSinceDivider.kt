package com.tether.app.protocol.helpers

import com.tether.app.protocol.i18n.tr

/**
 * lib/new-since-divider.ts (w105 / w107 / v182): the transcript divider that marks what arrived after the operator last
 * saw a session. Pure rules only (no I/O, no clock, no argument mutation); the shell captures the mark when a session is
 * opened and the transcript places the divider.
 *
 * The divider agrees with the sidebar's New pill ([historyRowUnread], lib/handover-unread.ts historyRowFlags): the pill
 * compares the seen mark against the live row's lastMessageAt, the START of the last turn, whoever started it. A turn the
 * operator started himself counts as new when it started after his seen mark. Subagent and background activity never count.
 */
object NewSinceDivider {
    /** The label, the web's `chat-view.tsx:4562-4563` (aria-label and text; the CSS uppercases the visible text). */
    val LABEL: String get() = tr("New since you left")

    /** new-since-divider.ts:19-25 NewSinceMark. */
    data class Mark(
        val historyId: String,
        /** The seen mark as it stood when the session was opened (before the open wrote a new one). */
        val mark: Long,
        /** The row's lastMessageAt at open: no turn that starts later (one arriving while open) can take the divider. */
        val ceiling: Double,
    )

    /** new-since-divider.ts:27-33 NewSinceRowAtOpen. */
    data class RowAtOpen(
        val historyId: String?,
        /** The sidebar row's own New pill condition. */
        val unread: Boolean?,
        val lastSeenAt: Long,
        val lastMessageAt: Long?,
    )

    /** handover-unread.ts:71-83 historyRowFlags, the `unread` half (the digest stays in the sidebar model). */
    fun historyRowUnread(
        handedOff: Boolean,
        isOpen: Boolean,
        liveStatus: String?,
        hasLive: Boolean,
        lastSeenAt: Long,
        liveLastMessageAt: Long?,
        liveUpdatedAt: Long?,
        historyUpdatedAt: Long,
    ): Boolean {
        if (handedOff) return false
        return !isOpen &&
            (!hasLive || liveStatus == "ready" || liveStatus == "exited") &&
            lastSeenAt < (liveLastMessageAt ?: liveUpdatedAt ?: historyUpdatedAt)
    }

    /** new-since-divider.ts:36-41: the mark to keep for a session being opened, or null when its row did not show New. */
    fun markAtOpen(row: RowAtOpen?): Mark? {
        if (row == null || row.unread != true) return null
        val id = row.historyId
        if (id.isNullOrEmpty()) return null
        return Mark(id, row.lastSeenAt, row.lastMessageAt?.toDouble() ?: Double.POSITIVE_INFINITY)
    }

    /**
     * new-since-divider.ts:49-51: the one choke point of every open path: the conversation on screen is a different one
     * from the last conversation opened. A moment with nothing open is not an open, so coming back to the same
     * conversation keeps its divider.
     */
    fun opened(lastOpened: String?, onScreen: String?): Boolean = !onScreen.isNullOrEmpty() && onScreen != lastOpened

    /** new-since-divider.ts:77-81 NewSinceOwnSeenReply (v182): the server's mark for the session just before this device's own write. */
    data class OwnSeenReply(val seenAt: Long, val prior: Long)

    /** new-since-divider.ts:62-73 NewSinceColdOpen: a cold link opens before its history row arrives. */
    data class ColdOpen(
        val historyId: String,
        /** This device's seen mark for the session as it stood at the open. */
        val preMark: Long,
        /** The live row at the open (its status and lastMessageAt are what the pill would have read). */
        val live: LiveLike?,
        /** The first mark this device wrote after the open (the open's own markSeen), once seen. */
        val ownMark: Long?,
    )

    data class LiveLike(val handedOff: Boolean, val status: String?, val lastMessageAt: Long?, val updatedAt: Long?)

    /** new-since-divider.ts:75-79 NewSinceHistoryLike. */
    data class HistoryLike(val historyId: String, val updatedAt: Long, val lastSeenAt: Long?)

    /** new-since-divider.ts:92-99: the snapshot for a cold open of [historyId], from the local seen marks before the open wrote. */
    fun coldOpen(historyId: String, localMarks: Map<String, Long>, live: LiveLike?): ColdOpen =
        ColdOpen(historyId, localMarks[historyId] ?: 0L, live, null)

    /** new-since-divider.ts:102-105: record the first local mark above the snapshot (the open's own write); the same object when nothing changes. */
    fun coldOpenNote(cold: ColdOpen, localMark: Long?): ColdOpen =
        if (cold.ownMark != null || localMark == null || localMark <= cold.preMark) cold else cold.copy(ownMark = localMark)

    /**
     * new-since-divider.ts:115-135: the mark for a cold open once its history row is there. A server mark at or past the open's
     * own write is that write coming back, so it is replaced by the server's mark from just before it (`ownReply.prior`, v182;
     * 0 when no answer to that write has arrived); an earlier server mark (another device saw it first) counts as in the sidebar.
     */
    fun coldOpenResolve(cold: ColdOpen, history: HistoryLike, ownReply: OwnSeenReply?): Mark? {
        val server = history.lastSeenAt ?: 0L
        val echo = cold.ownMark != null && server >= cold.ownMark
        val prior = if (ownReply != null && ownReply.seenAt == cold.ownMark) ownReply.prior else 0L
        val trusted = if (echo) prior else server
        val lastSeenAt = maxOf(cold.preMark, trusted)
        val live = cold.live
        val unread = historyRowUnread(
            handedOff = live?.handedOff == true,
            isOpen = false,
            liveStatus = live?.status,
            hasLive = live != null,
            lastSeenAt = lastSeenAt,
            liveLastMessageAt = live?.lastMessageAt,
            liveUpdatedAt = live?.updatedAt,
            historyUpdatedAt = history.updatedAt,
        )
        val lastMessageAt = live?.lastMessageAt?.takeIf { it != 0L } ?: history.updatedAt
        return markAtOpen(RowAtOpen(cold.historyId, unread, lastSeenAt, lastMessageAt))
    }

    /** One render of a cold open (new-since-divider.ts:143-153); [stepMark] is [Unresolved] while the row has not arrived. */
    data class ColdStep(val cold: ColdOpen?, val resolved: Boolean = false, val mark: Mark? = null)

    fun coldOpenStep(cold: ColdOpen, localMark: Long?, history: HistoryLike?, ownReply: OwnSeenReply?): ColdStep {
        val noted = coldOpenNote(cold, localMark)
        if (history == null || history.historyId != noted.historyId) return ColdStep(noted)
        return ColdStep(null, resolved = true, mark = coldOpenResolve(noted, history, ownReply))
    }

    /**
     * new-since-divider.ts:166-181: the id of the turn the divider goes before: the first turn whose start is after the mark
     * (and not after the ceiling). None when there is no mark, no such turn, the turn is still an unloaded stub (index below
     * [trimmedCount]), or it is the first turn of the whole conversation (everything is new, so there is nothing to divide).
     * A turn with no start time is treated as old.
     */
    fun dividerTurnId(turnOrder: List<String>, startedAt: (String) -> Double?, trimmedCount: Int, since: Mark?): String? {
        if (since == null) return null
        for ((index, turnId) in turnOrder.withIndex()) {
            val at = startedAt(turnId)
            if (at == null || !at.isFinite() || at <= since.mark || at > since.ceiling) continue
            if (index == 0 || index < trimmedCount) return null
            return turnId
        }
        return null
    }
}
