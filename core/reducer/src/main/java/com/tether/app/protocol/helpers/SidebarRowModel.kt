package com.tether.app.protocol.helpers

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn

/**
 * ta-z0k0 (S3a): the pure decisions behind the redesigned sidebar rows, ported from tether ac67c5e4 lib/sidebar-row-model.ts
 * (rowBadge, newTurnsText, rowStatusKind, handoverAgeAt, workspaceOpenCounts, rowMenuGroups). No Compose, no I/O, no clock.
 * Oracle: [SidebarRowModelTest], a hand copy of tests/sidebar-row-model.test.mjs @ ac67c5e4ffdb1fcfa3b4176929cdecb407b7b19c.
 */
object SidebarRowModel {
    /** The ONE badge slot of a row. Priority: "N new turns" > "New" > "Current" (D-L34-15). */
    sealed interface RowBadge {
        data class Turns(val n: Int) : RowBadge
        data object New : RowBadge
        data object Current : RowBadge
    }

    /** `digest` = the row has a digest at all; [newTurns] is its count (null = none). */
    data class RowDigestFacts(val newTurns: Int? = null)

    /** v194 (lib/sidebar-row-model.ts newTurnCount): the server's [unseenTurns], else the digest's count. */
    fun newTurnCount(digest: RowDigestFacts?, unseenTurns: Int?): Int = unseenTurns ?: digest?.newTurns ?: 0

    fun rowBadge(unread: Boolean = false, digest: RowDigestFacts? = null, isGroupHead: Boolean = false, unseenTurns: Int? = null): RowBadge? {
        val n = newTurnCount(digest, unseenTurns)
        if (n > 0) return RowBadge.Turns(n)
        if (unread || digest != null) return RowBadge.New
        if (isGroupHead) return RowBadge.Current
        return null
    }

    /** `1 new turn` / `N new turns` / `99+ new turns` (the visible text). */
    fun newTurnsText(n: Int): String {
        val shown = if (n > 99) "99+" else n.toString()
        return trn(n, "{n} new turn", "{n} new turns", "n" to shown)
    }

    enum class RowStatusKind { Waiting, Active, Background, Failed, Handed, Ready, Exited, History }

    /** The live fields the status word reads: [status] is the wire word (ready/active/waiting/exited). */
    data class RowLiveFacts(
        val status: String,
        val handedOffTo: String? = null,
        val activity: com.tether.app.protocol.model.SessionActivity? = null,
        val runtimeArchived: Boolean = false,
    )

    /**
     * D-L34-20: Needs you > Active > Working in background / Failed ([SessionDisplayRule]) > Handed over > Ready / Ended; a row with
     * no live session is History.
     */
    fun rowStatusKind(live: RowLiveFacts?, now: Long = System.currentTimeMillis()): RowStatusKind {
        if (live == null) return RowStatusKind.History
        val movedOn = !live.handedOffTo.isNullOrEmpty() || live.runtimeArchived
        val kind = when (SessionDisplayRule.display(live.status, live.activity, movedOn, now).state) {
            SessionDisplayRule.State.Waiting -> RowStatusKind.Waiting
            SessionDisplayRule.State.Active -> RowStatusKind.Active
            SessionDisplayRule.State.Background -> RowStatusKind.Background
            SessionDisplayRule.State.Failed -> RowStatusKind.Failed
            SessionDisplayRule.State.Exited -> RowStatusKind.Exited
            SessionDisplayRule.State.Ready -> RowStatusKind.Ready
        }
        val idle = kind == RowStatusKind.Ready || kind == RowStatusKind.Exited
        return if (idle && !live.handedOffTo.isNullOrEmpty()) RowStatusKind.Handed else kind
    }

    val HANDED_OVER_WORD: String get() = tr("Handed over")

    /** The instant "Handed over · age" counts from: the successor's start, else the source's last update. */
    fun handoverAgeAt(sourceUpdatedAt: Long, successorStartedAt: Long? = null): Long = successorStartedAt ?: sourceUpdatedAt

    /** [runtimeArchived] is `live.runtimeArchived` (false for a history row). */
    data class CountableRow(val workspace: String?, val runtimeArchived: Boolean = false)

    data class WorkspaceCounts(val byWorkspace: Map<String, Int>, val placed: Int, val unplaced: Int, val total: Int)

    /** D-L34-5/22: every non-archived session of a block, lens-independent; a row outside every block is `unplaced`, not dropped. */
    fun workspaceOpenCounts(rows: List<CountableRow>, workspaces: List<String>): WorkspaceCounts {
        val by = LinkedHashMap<String, Int>()
        for (w in workspaces) by[w] = 0
        var placed = 0
        var unplaced = 0
        for (row in rows) {
            if (row.runtimeArchived) continue
            val w = row.workspace
            if (w != null && by.containsKey(w)) {
                by[w] = (by[w] ?: 0) + 1
                placed += 1
            } else {
                unplaced += 1
            }
        }
        return WorkspaceCounts(by, placed, unplaced, placed + unplaced)
    }

    enum class RowMenuItemId { Rename, Pin, RestartEngine, Handover, CopyId, CopyPath, CopyResume, StopPrograms, End }

    data class RowMenuFacts(
        val hasLive: Boolean,
        val endable: Boolean,
        val cwd: String,
        val resumeCommand: String? = null,
        val handoverAvailable: Boolean,
        /** R6: the open session's row, a persistent engine, restart row facts true ([RestartEngineUi.rowFacts]). */
        val restartAvailable: Boolean = false,
        /** W122 DMN-4A: the "Stop programs this session started…" row exists (a Tether session, live or ended, on a v193+ server). */
        val stopProgramsAvailable: Boolean = false,
    )

    /** D-L34-16: each item keeps its source's gate; groups manage / copy / end, an empty group is dropped. */
    fun rowMenuGroups(facts: RowMenuFacts): List<List<RowMenuItemId>> {
        val manage = ArrayList<RowMenuItemId>()
        if (facts.hasLive) { manage += RowMenuItemId.Rename; manage += RowMenuItemId.Pin }
        if (facts.hasLive && facts.restartAvailable) manage += RowMenuItemId.RestartEngine
        if (facts.hasLive && facts.handoverAvailable) manage += RowMenuItemId.Handover
        val copy = ArrayList<RowMenuItemId>()
        if (facts.hasLive) copy += RowMenuItemId.CopyId
        if (facts.cwd.isNotEmpty()) copy += RowMenuItemId.CopyPath
        if (facts.hasLive && !facts.resumeCommand.isNullOrEmpty()) copy += RowMenuItemId.CopyResume
        // W122 DMN-4 (lib/sidebar-row-model.ts): the last group, before End; an ended or archived session keeps it alone.
        val end = ArrayList<RowMenuItemId>()
        if (facts.hasLive && facts.stopProgramsAvailable) end += RowMenuItemId.StopPrograms
        if (facts.endable) end += RowMenuItemId.End
        return listOf<List<RowMenuItemId>>(manage, copy, end).filter { it.isNotEmpty() }
    }
}
