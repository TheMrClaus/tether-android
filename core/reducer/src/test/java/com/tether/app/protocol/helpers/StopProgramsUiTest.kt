package com.tether.app.protocol.helpers

import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.ServerMessage.StopSessionProgramsResult
import com.tether.app.protocol.StopProgram
import com.tether.app.protocol.StopProgramId
import com.tether.app.protocol.helpers.StopProgramsUi.Turn
import com.tether.app.protocol.helpers.StopProgramsUi.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W122 DMN-4A: the port of tether lib/stop-programs-ui.ts (bk/w122-int e777c7dd): copy, the reply folds and the commit. */
class StopProgramsUiTest {
    private val p1 = StopProgram(11, "a", 0L, "npm run dev")
    private fun reply(dryRun: Boolean = true, reason: String? = null, error: String? = null, programs: List<StopProgram> = listOf(p1), more: List<StopProgramId>? = null, total: Int = 1, turnActive: Boolean = false, customLaunch: Boolean = false, stopped: Int? = null, still: List<StopProgram>? = null, newSince: Int? = null) =
        StopSessionProgramsResult("s1", "r", dryRun, reason, error, turnActive, engineWarm = true, total = total, programs = programs, truncated = more != null, moreIds = more, customLaunch = customLaunch, stopped = stopped, stillRunning = still, newSince = newSince)

    @Test fun theStringsAreTheWebsVerbatim() {
        assertEquals("Stop programs this session started…", StopProgramsUi.ROW_LABEL)
        assertEquals("Shows each one before anything stops.", StopProgramsUi.ROW_LINE)
        assertEquals("Can’t list these programs yet", StopProgramsUi.TITLE_CUSTOM_LAUNCH)
        assertEquals("Busy with another stop", StopProgramsUi.TITLE_BUSY)
        assertEquals("Couldn’t finish stopping", StopProgramsUi.TITLE_STOP_FAILED)
        assertEquals("Stop 1 program", StopProgramsUi.commitLabel(1, Turn.None))
        assertEquals("Stop turn and 3 programs", StopProgramsUi.commitLabel(3, Turn.Started))
        assertEquals("…and 4 more, also stopped", StopProgramsUi.moreRow(4))
        assertEquals("pid 11 · started 2 h ago", StopProgramsUi.meta(p1, 2 * 3_600_000L))
        assertEquals("pid 11", StopProgramsUi.meta(p1.copy(startedAt = null), 0))
        assertEquals("Stopped 2 programs. The agent’s engine is closed; your next message starts it again.", StopProgramsUi.doneBody(2, true))
    }

    @Test fun theDryRunFoldsEveryState() {
        assertEquals(View.Error(StopProgramsUi.ERROR_BODY), StopProgramsUi.fromDry(null))
        assertEquals(View.Refused(StopProgramsUi.REFUSED_OWNER), StopProgramsUi.fromDry(reply(reason = "not_owner")))
        assertEquals(View.Refused(StopProgramsUi.UNAVAILABLE), StopProgramsUi.fromDry(reply(reason = "unavailable")))
        assertEquals(View.Busy, StopProgramsUi.fromDry(reply(reason = "busy")))
        assertEquals(View.Empty(engineWarm = true, customLaunch = true), StopProgramsUi.fromDry(reply(programs = emptyList(), customLaunch = true)))
        val listed = StopProgramsUi.fromDry(reply(more = listOf(StopProgramId(12, "b")), total = 2, turnActive = true)) as View.Listed
        assertEquals(Turn.Running, listed.turn)
        assertEquals(2, listed.total)
    }

    @Test fun onlyTethersOwnServerLinesAreShown() {
        assertEquals(View.Error("Nothing was listed to stop."), StopProgramsUi.fromDry(reply(reason = "failed", error = " Nothing was listed\nto stop. ")))
        assertEquals(View.Error(StopProgramsUi.ERROR_BODY), StopProgramsUi.fromDry(reply(reason = "failed", error = "cgroup read failed")))
        assertEquals(View.StopFailed(StopProgramsUi.STOP_FAILED_BODY), StopProgramsUi.fromCommit(View.Checking, reply(dryRun = false, error = "EPERM")))
    }

    @Test fun theCommitIsTheCountedIdentitiesAndOnlyFromAList() {
        val listed = StopProgramsUi.fromDry(reply(more = listOf(StopProgramId(12, "b")), total = 2))
        assertEquals(StopProgramsUi.Commit(false, listOf(StopProgramId(11, "a"), StopProgramId(12, "b"))), StopProgramsUi.commitOf(listed))
        assertNull(StopProgramsUi.commitOf(StopProgramsUi.stopping(listed)))
        assertNull(StopProgramsUi.commitOf(View.Checking))
        assertTrue(StopProgramsUi.commitOf(StopProgramsUi.fromDry(reply(turnActive = true)))!!.force)
    }

    @Test fun theCommitReplyFolds() {
        val stopping = StopProgramsUi.stopping(StopProgramsUi.fromDry(reply()))
        assertEquals(View.NoReply, StopProgramsUi.fromCommit(stopping, null))
        assertEquals(Turn.Started, (StopProgramsUi.fromCommit(stopping, reply(dryRun = false, reason = "turn active")) as View.Listed).turn)
        assertEquals(View.Done(1, true, 2), StopProgramsUi.fromCommit(stopping, reply(dryRun = false, stopped = 1, newSince = 2)))
        val partial = StopProgramsUi.fromCommit(stopping, reply(dryRun = false, stopped = 1, total = 1, still = listOf(p1.copy(failReason = "refused")))) as View.Partial
        assertEquals(2, partial.total)
        assertEquals("The system would not let Tether stop it.", StopProgramsUi.failReasonLine("refused"))
        assertEquals("Couldn’t stop it.", StopProgramsUi.failReasonLine("new"))
    }

    /**
     * W123 DMN-W (N5): a server that lists a custom-launch (wrapper) session's programs answers the plain reply with
     * NO `customLaunch` key, and the confirm lists them like any session's. A v0.2.39 server (and an override it
     * cannot list yet) still answers `customLaunch: true` with no programs: that keeps the custom-launch line.
     */
    @Test fun aNewServersWrapperReplyListsItsProgramsAndAnOldServersCustomLaunchReplyKeepsItsLine() {
        val wrapper = """{"type":"stop_session_programs_result","sessionId":"jc1","requestId":"r1","dryRun":true,"turnActive":false,"engineWarm":true,"total":2,""" +
            """"programs":[{"pid":48213,"startTime":"123456","startedAt":1700000000000,"command":"npm run dev"},{"pid":48214,"startTime":"123457","command":"vite"}],"truncated":false}"""
        val fresh = StopProgramsUi.fromDry(ServerMessage.parse(wrapper) as StopSessionProgramsResult) as View.Listed
        assertEquals(listOf(48213L, 48214L), fresh.programs.map { it.pid })
        assertEquals(2, fresh.total)
        assertEquals(StopProgramsUi.TITLE, StopProgramsUi.title(fresh))
        assertEquals(StopProgramsUi.lead("jean-claude"), StopProgramsUi.lead(fresh, "jean-claude", restartAvailable = true))
        assertEquals(StopProgramsUi.Commit(false, listOf(StopProgramId(48213, "123456"), StopProgramId(48214, "123457"))), StopProgramsUi.commitOf(fresh))

        val old = """{"type":"stop_session_programs_result","sessionId":"jc1","requestId":"r1","dryRun":true,"turnActive":false,"engineWarm":true,"total":0,""" +
            """"programs":[],"truncated":false,"customLaunch":true}"""
        val legacy = StopProgramsUi.fromDry(ServerMessage.parse(old) as StopSessionProgramsResult)
        assertEquals(View.Empty(engineWarm = true, customLaunch = true), legacy)
        assertEquals(StopProgramsUi.TITLE_CUSTOM_LAUNCH, StopProgramsUi.title(legacy))
        assertEquals(StopProgramsUi.CUSTOM_LAUNCH_BODY, StopProgramsUi.lead(legacy, "jean-claude", restartAvailable = true))
        assertNull("nothing to commit on the custom-launch line", StopProgramsUi.commitOf(legacy))

        // The same reply shape with nothing running, from a new server: the plain empty state, not the custom-launch line.
        val none = StopProgramsUi.fromDry(ServerMessage.parse(old.replace(",\"customLaunch\":true", "")) as StopSessionProgramsResult)
        assertEquals(StopProgramsUi.TITLE_EMPTY, StopProgramsUi.title(none))
        assertEquals("${StopProgramsUi.EMPTY_BODY} ${StopProgramsUi.EMPTY_RESTART_HINT}", StopProgramsUi.lead(none, "jean-claude", restartAvailable = true))
    }

    @Test fun theRowNeedsALiveSessionAndAV193Server() {
        assertTrue(StopProgramsUi.rowAvailable(true, 193))
        assertFalse(StopProgramsUi.rowAvailable(true, 192))
        assertFalse(StopProgramsUi.rowAvailable(true, null))
        assertFalse(StopProgramsUi.rowAvailable(false, 200))
    }
}
