package com.tether.app.protocol.helpers

import com.tether.app.protocol.helpers.SessionDisplayRule.Display
import com.tether.app.protocol.helpers.SessionDisplayRule.State
import com.tether.app.protocol.model.SessionActivity
import com.tether.app.protocol.tree.JsNum
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.js
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** W126: tether tests/session-display.test.mjs, ported case by case (row classes and the phone tone live in the row's own tests). */
class SessionDisplayRuleTest {
    private fun act(state: String, reason: String? = null, agents: Int = 0, until: Long? = null) = SessionActivity(state, 1, reason, agents, until)

    private fun display(status: String, activity: SessionActivity? = null, now: Long = 10, movedOn: Boolean = false) =
        SessionDisplayRule.display(status, activity, movedOn, now)

    @Test fun anOldServerSendsNoActivitySoStatusAloneDecides() {
        for ((status, state) in listOf("ready" to State.Ready, "active" to State.Active, "waiting" to State.Waiting, "exited" to State.Exited)) {
            assertEquals(state, display(status).state)
            assertEquals(status == "active" || status == "waiting", display(status).working)
        }
    }

    @Test fun subAgentsAfterTheReplyWorkInBackgroundWhileATurnAndAQuestionStillWin() {
        assertEquals(Display(State.Background, working = true), display("ready", act("running", agents = 1)))
        assertEquals(State.Active, display("active", act("running", agents = 1)).state)
        assertEquals(State.Waiting, display("ready", act("needs_you")).state)
        assertEquals(State.Exited, display("exited", act("running", agents = 1)).state)
        assertEquals(State.Ready, display("ready", act("ready")).state)
    }

    @Test fun failedShowsItsReasonUntilUntilAndIsNeverRunningWork() {
        val limited = act("failed", reason = "rate_limit", until = 100)
        assertEquals(Display(State.Failed, "rate_limit"), display("ready", limited, now = 99))
        assertEquals(Display(State.Ready), display("ready", limited, now = 100))
        assertEquals(State.Active, display("active", limited).state)
        val busy = act("failed", reason = "error", agents = 2, until = 100)
        assertEquals(false, display("ready", busy, now = 99).working)
        assertEquals(State.Background, display("ready", busy, now = 100).state)
    }

    @Test fun aHandedOffOrArchivedSessionNeverReadsFailedButItsAgentsStillShow() {
        assertEquals(Display(State.Ready), display("ready", act("failed", reason = "rate_limit"), movedOn = true))
        assertEquals(State.Background, display("ready", act("failed", reason = "rate_limit", agents = 1), movedOn = true).state)
        for (mark in listOf("handedOffTo" to js("next"), "runtimeArchived" to js(true))) {
            val live = JsObj.of(
                "status" to JsStr("ready"),
                "activity" to JsObj.of("state" to JsStr("failed"), "since" to JsNum(1.0)),
                mark.first to mark.second,
            )
            // GH #350: an archived one also says so.
            assertEquals(Display(State.Ready, archived = mark.first == "runtimeArchived"), SessionDisplayRule.of(live, 10))
        }
    }

    @Test fun theRowFormReadsActivityTolerantly() {
        fun live(activity: JsObj) = JsObj.of("status" to JsStr("ready"), "activity" to activity)
        val failed = JsObj.of("state" to JsStr("failed"), "since" to JsNum(1.0), "reason" to JsStr("auth"), "until" to JsNum(100.0))
        assertEquals(Display(State.Failed, "auth"), SessionDisplayRule.of(live(failed), 99))
        assertEquals(Display(State.Ready), SessionDisplayRule.of(live(failed), 100))
        assertEquals(Display(State.Ready), SessionDisplayRule.of(live(JsObj.of("state" to JsStr("dreaming"), "since" to JsNum(1.0))), 10))
    }

    @Test fun words() {
        assertEquals("Working in background", SessionDisplayRule.words(Display(State.Background)))
        assertEquals("Failed", SessionDisplayRule.words(Display(State.Failed, "error")))
        assertEquals("Failed", SessionDisplayRule.words(Display(State.Failed)))
        assertEquals("Failed · Signed out", SessionDisplayRule.words(Display(State.Failed, "auth")))
        assertEquals("Failed · Rate limited", SessionDisplayRule.words(Display(State.Failed, "rate_limit")))
        assertEquals("Failed · Outcome unknown", SessionDisplayRule.words(Display(State.Failed, "outcome_unknown")))
        assertEquals("Failed · Interrupted", SessionDisplayRule.words(Display(State.Failed, "interrupted")))
        assertNull(SessionDisplayRule.words(Display(State.Ready)))
        assertEquals(true, SessionDisplayRule.isTurnError(Display(State.Failed, "error")))
        assertEquals(false, SessionDisplayRule.isTurnError(Display(State.Failed, "rate_limit")))
    }
}
