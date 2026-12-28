package com.tether.app.protocol.helpers

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.HistorySession
import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsStr

/**
 * W126: the folder block a session is LISTED in (`listCwd`, else `cwd`), ported from tether lib/session-list-home.ts and
 * lib/sidebar-workspaces.ts placeSidebarRows. Display only: never read for running, files, git, terminal or copying a path.
 */
object SessionListHome {
    /** A session's own list home. The wire's `cwd` is already the operator-selected checkout. */
    fun homeOf(session: AgentSession): String = session.listCwd?.takeIf { it.isNotEmpty() } ?: session.cwd

    private fun chatKey(session: AgentSession): String? =
        session.resumeTargetNativeId?.takeIf { it.isNotEmpty() } ?: session.nativeSessionId?.takeIf { it.isNotEmpty() }

    class Homes internal constructor(private val byChat: Map<String, String>, val byHistoryId: Map<String, String>) {
        fun of(session: AgentSession): String = chatKey(session)?.let(byChat::get) ?: homeOf(session)
    }

    /**
     * Where each session of one list is shown. The records of one native chat list together, in the home of the most recently
     * updated one. A chat no record of which carries `listCwd` is untouched: every record keeps its own folder.
     */
    fun homes(sessions: List<AgentSession>): Homes {
        fun shared(keyOf: (AgentSession) -> String?): Map<String, String> {
            val latest = LinkedHashMap<String, AgentSession>()
            val listed = LinkedHashSet<String>()
            for (session in sessions) {
                val key = keyOf(session)?.takeIf { it.isNotEmpty() } ?: continue
                val kept = latest[key]
                if (kept == null || session.updatedAt > kept.updatedAt) latest[key] = session
                if (!session.listCwd.isNullOrEmpty()) listed += key
            }
            return listed.associateWith { homeOf(latest.getValue(it)) }
        }
        return Homes(shared(::chatKey), shared { it.historyId })
    }

    /** The block key of the sessions no listed workspace holds. Not a path, so it never matches a folder. */
    const val OTHER_WORKSPACE = "::other-folders"
    val OTHER_NAME: String get() = tr("Other folders")

    data class Block(val workspace: String, val live: List<AgentSession>, val histories: List<HistorySession>)

    /**
     * What each block is built from: its live rows (by list home) and its history entries. A history entry follows the listed
     * row of its chat, so one chat never shows in two blocks. A visible, unarchived session whose home is in no listed
     * workspace goes to one last block, [OTHER_WORKSPACE], which exists only then.
     */
    fun placeSidebarRows(
        workspaces: List<String>,
        visible: List<AgentSession>,
        all: List<AgentSession>,
        historiesByCwd: Map<String, List<HistorySession>>,
    ): List<Block> {
        val homes = homes(all)
        val roots = JsArr.of(workspaces.map { JsStr(it) })
        fun groupOf(cwd: String): String? = SidebarWorkspaces.workspaceGroupFor(JsStr(cwd), roots)
        val outside = visible.filter { !it.runtimeArchived && groupOf(homes.of(it)) == null }
        // Chats shown in the Other block, unless a listed block has a row of the same chat too.
        val inBlocks = visible.filter { groupOf(homes.of(it)) != null }.mapNotNullTo(HashSet()) { it.historyId }
        // Where a history entry goes instead of its own folder's block. A listed chat whose home has no block is not moved.
        val moved = LinkedHashMap<String, String>()
        for ((historyId, home) in homes.byHistoryId) groupOf(home)?.let { moved[historyId] = it }
        for (session in outside) session.historyId?.takeIf { it.isNotEmpty() && it !in inBlocks }?.let { moved[it] = OTHER_WORKSPACE }
        val movedRows = LinkedHashMap<String, HistorySession>()
        for (history in historiesByCwd.values.flatten()) if (history.historyId in moved) movedRows[history.historyId] = history
        fun movedInto(block: String) = movedRows.values.filter { moved[it.historyId] == block }
        val blocks = workspaces.map { workspace ->
            Block(
                workspace,
                visible.filter { groupOf(homes.of(it)) == workspace },
                historiesByCwd[workspace].orEmpty().filter { it.historyId !in moved && groupOf(it.cwd) == workspace } + movedInto(workspace),
            )
        }
        return if (outside.isEmpty()) blocks else blocks + Block(OTHER_WORKSPACE, outside, movedInto(OTHER_WORKSPACE))
    }
}
