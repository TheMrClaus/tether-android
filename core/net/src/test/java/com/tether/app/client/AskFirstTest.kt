package com.tether.app.client

import com.tether.app.protocol.ClientMessage
import com.tether.app.protocol.model.AgentSession
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v190 (tth-l9im): OpenCode's "Ask first" (web chat-view.tsx:3152-3158, hooks/use-tether.ts:2658): when it is offered, what it sends, what the guard refuses. */
class AskFirstTest {
    private fun session(rules: String? = "native", provider: String = "opencode", gen: String? = OPENCODE_V2, readOnly: Boolean = false) = AgentSession(
        id = "s1", provider = provider, name = "n", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1, readOnly = readOnly,
        engineGeneration = gen, approvalRules = rules?.let { JsonPrimitive(it) },
    )

    private fun controls(s: AgentSession, busy: Boolean = false) = ComposerControlsModel.derive(s, null, null, emptyList(), busy = busy)

    @Test fun offeredOnAnOpencodeV2RowThatCarriesTheResolvedValue() {
        assertEquals(AskFirstControl(on = false, appliesNextMessage = false), controls(session("native")).askFirst)
        assertEquals(AskFirstControl(on = true, appliesNextMessage = false), controls(session("ask")).askFirst)
        assertEquals("a running turn: the change applies when it ends", AskFirstControl(true, true), controls(session("ask"), busy = true).askFirst)
    }

    @Test fun notOfferedWithoutTheValueOrOnAnotherEngineOrAReadOnlyRow() {
        assertNull("an older server sends no value", controls(session(null)).askFirst)
        assertNull("a hostile value", controls(session("yolo")).askFirst)
        assertNull("not opencode", controls(session("ask", provider = "claude")).askFirst)
        assertNull("legacy opencode", controls(session("ask", gen = null)).askFirst)
        assertNull("read-only", controls(session("ask", readOnly = true)).askFirst)
    }

    private fun check(c: SessionControl, s: AgentSession) = SessionControlsGuard.check(s, null, null, null, c, null, 191)

    @Test fun theGuardAllowsTheFlipAndRefusesAStaleOne() {
        assertNull(check(SessionControl.AskFirst(true), session("native")))
        assertNull(check(SessionControl.AskFirst(false), session("ask")))
        assertEquals(ControlResult.NotOffered, check(SessionControl.AskFirst(true), session("ask")))
        assertEquals(ControlResult.NotOffered, check(SessionControl.AskFirst(false), session("native")))
        assertEquals("no value on the row", ControlResult.NotOffered, check(SessionControl.AskFirst(true), session(null)))
    }

    @Test fun theFrameIsSetApprovalRulesWithTheWebsValues() {
        assertEquals(ClientMessage.SetApprovalRules("s1", "ask"), SessionControlsGuard.frame("s1", SessionControl.AskFirst(true), "op"))
        assertEquals(ClientMessage.SetApprovalRules("s1", "native"), SessionControlsGuard.frame("s1", SessionControl.AskFirst(false), "op"))
    }
}
