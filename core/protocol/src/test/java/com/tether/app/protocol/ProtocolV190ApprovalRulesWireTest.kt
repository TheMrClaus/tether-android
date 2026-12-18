package com.tether.app.protocol

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** v190 (tth-l9im, lib/protocol.ts:1272): the row's `approvalRules`, `create.approvalRules` and `set-approval-rules`. */
class ProtocolV190ApprovalRulesWireTest {
    private fun row(extra: String) =
        (ServerMessage.parse("""{"type":"session","session":{"id":"s1","provider":"opencode","name":"n","cwd":"/w","status":"idle","startedAt":1,"updatedAt":2$extra}}""") as ServerMessage.SessionUpdate).session

    @Test fun theRowCarriesTheResolvedValueAndAHostileOneNeverDropsIt() {
        assertEquals("ask", row(""","approvalRules":"ask"""").approvalRulesValue)
        assertEquals("native", row(""","approvalRules":"native"""").approvalRulesValue)
        assertNull(row("").approvalRulesValue)
        for (bad in listOf("42", "true", "null", "\"yolo\"", "[\"ask\"]")) assertNull("hostile $bad", row(""","approvalRules":$bad""").approvalRulesValue)
    }

    @Test fun theSwitchFrameIsTheWebsShape() {
        assertEquals(
            JsonObject(mapOf("type" to JsonPrimitive("set-approval-rules"), "sessionId" to JsonPrimitive("s1"), "approvalRules" to JsonPrimitive("ask"))),
            ClientMessage.SetApprovalRules("s1", "ask").toJsonObject(),
        )
        assertEquals(ClientMessage.SetApprovalRules("s1", "native", "r1"), ClientMessage.decode(ClientMessage.SetApprovalRules("s1", "native", "r1").toJsonObject()).getOrThrow())
    }

    @Test fun createCarriesApprovalRulesOnlyWhenSet() {
        val plain = ClientMessage.Create(provider = "opencode").toJsonObject()
        assertNull(plain["approvalRules"])
        val withRules = ClientMessage.Create(provider = "opencode", approvalRules = "ask")
        assertEquals(JsonPrimitive("ask"), withRules.toJsonObject()["approvalRules"])
        assertEquals(withRules, ClientMessage.decode(withRules.toJsonObject()).getOrThrow())
    }
}
