package com.tether.app.ui.sidebar

import com.tether.app.protocol.helpers.SidebarRowModel
import com.tether.app.protocol.helpers.SidebarRowModel.RowLiveFacts
import com.tether.app.protocol.helpers.SidebarRowModel.RowStatusKind
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.SessionActivity
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test
import com.tether.app.protocol.helpers.SessionSidebar as Web

/** W126: the list's filter, chip, block counts and status kind read a session's `activity` (the web's cases in its sidebar tests). */
class SidebarActivityTest {
    private val F = SidebarFixtures

    private fun activity(state: String, reason: String? = null, agents: Int? = null, until: Long? = null) = JsonObject(
        buildMap {
            put("state", JsonPrimitive(state))
            put("since", JsonPrimitive(F.NOW))
            reason?.let { put("reason", JsonPrimitive(it)) }
            agents?.let { put("agents", JsonPrimitive(it)) }
            until?.let { put("until", JsonPrimitive(it)) }
        },
    )

    private fun session(id: String, activity: JsonObject?): AgentSession =
        F.live(id, id, cwd = F.APP, ago = 1).copy(activity = activity)

    private val busy = activity("running", agents = 1)
    private val broke = activity("failed", reason = "rate_limit", until = F.NOW + 60_000)

    private fun inProgress(activity: JsonObject, now: Long = F.NOW) = Web.hasWorkInProgress(
        com.tether.app.protocol.tree.JsObj.of("live" to SidebarModel.liveJs(session("a", activity))),
        now,
    )

    @Test fun activeKeepsBackgroundWorkAndLeavesOutFailedAndIdle() {
        assertEquals(true, inProgress(busy))
        assertEquals(false, inProgress(broke))
        assertEquals(false, inProgress(activity("ready")))
        // Failed comes before "sub-agent running": counted as Failed, in one place only.
        assertEquals(false, inProgress(activity("failed", reason = "error", agents = 1)))
    }

    @Test fun theChipAndTheBlockCountsUseTheSameRule() {
        val sessions = listOf(session("busy", busy), session("broke", broke), session("idle", null))
        val rows = sessions.map { com.tether.app.protocol.tree.JsObj.of("live" to SidebarModel.liveJs(it)) }
        assertEquals(1, Web.countRailChips(rows, F.NOW).running)
        assertEquals(WorkspaceActivity(0, 1), SidebarModel.projectActivity(sessions, listOf(F.APP), F.NOW)[F.APP])
    }

    @Test fun backgroundWorkAndAFailedMarkComeBeforeHandedOver() {
        fun kind(activity: SessionActivity?, handedOffTo: String? = null, now: Long = 10) =
            SidebarRowModel.rowStatusKind(RowLiveFacts("ready", handedOffTo, activity), now)
        assertEquals(RowStatusKind.Background, kind(SessionActivity("running", 1, agents = 1), handedOffTo = "x"))
        assertEquals(RowStatusKind.Failed, kind(SessionActivity("failed", 1, reason = "auth")))
        assertEquals(RowStatusKind.Handed, kind(SessionActivity("failed", 1, reason = "auth"), handedOffTo = "x"))
        assertEquals(RowStatusKind.Ready, kind(SessionActivity("failed", 1, until = 10)))
    }
}
