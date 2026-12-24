package com.tether.app.client

import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsCodec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.WebSocket
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v194 (tth-npv): a request no turn owns is decided with the existing `approval` / `question` frames, no turn running. A refused
 * one opens again; a closed one is not actionable.
 */
class SessionRequestConsentTest {
    private val h = ConnectionHarness()

    @After fun tearDown() = h.close()

    private fun stateJson(): String = JsCodec.toJson(
        foldTree(
            freshTree(),
            evNullTurn("session_approval_request", seq = 1, ts = 1) {
                put("requestId", "x-ok"); put("name", "Delete the cache?"); putJsonObject("input") { put("message", "It is rebuilt later.") }
            },
            evNullTurn("session_question_request", seq = 2, ts = 2) {
                put("requestId", "x-list")
                putJsonArray("questions") {
                    addJsonObject { put("question", "Which branch?"); put("header", ""); putJsonArray("options") { addJsonObject { put("label", "main") }; addJsonObject { put("label", "dev") } } }
                }
            },
            evNullTurn("session_question_request", seq = 3, ts = 3) {
                put("requestId", "x-text")
                putJsonArray("questions") {
                    addJsonObject { put("question", "Commit message"); put("header", ""); putJsonArray("options") {}; put("multiline", true); put("prefill", "wip") }
                }
            },
        ),
    ).toString()

    private fun connected(): Pair<RealTetherClient, WebSocket> {
        val client = h.newClient()
        h.enqueueConnect()
        client.start()
        val ws = h.nextSocket()
        h.handshake(ws, readyWithSessions("s1"))
        client.attach("s1")
        h.expectFrame("attach")
        ws.send(snapshotFrame("s1", 3, stateJson()))
        h.await(client.liveSessions) { "s1" in it }
        return client to ws
    }

    private fun frames(): List<JsonObject> = h.framesUntilBarrier().filter { it.type() == "approval" || it.type() == "question" }

    private fun fp(client: TetherClient, requestId: String): String {
        val tree = client.projectionTrees.value["s1"]
        val origin = client.consentOrigin.value ?: return ""
        val request = ConsentGuard.pendingApproval(tree, requestId) ?: ConsentGuard.pendingQuestion(tree, requestId) ?: return ""
        return ConsentGuard.fingerprint(origin, ConsentGuard.SESSION_TURN, request)
    }

    private fun answer(client: TetherClient, id: String, picks: List<ConsentGuard.QuestionPick>, skipped: Set<Int> = emptySet()) =
        client.answerQuestion("s1", id, fp(client, id), picks, skipped)

    private fun JsonObject.answers() = this["answers"]!!.jsonObject

    @Test fun anApprovalGoesOutOnceAndARefusalOpensItAgain() {
        val (client, ws) = connected()
        assertEquals(ConsentResult.Sent, client.approval("s1", "x-ok", fp(client, "x-ok"), decision = "allow"))
        assertEquals(ConsentResult.AlreadyDecided, client.approval("s1", "x-ok", fp(client, "x-ok"), decision = "allow"))
        assertEquals(listOf("allow"), frames().map { it["decision"]!!.jsonPrimitive.content })
        ws.send("""{"type":"error","message":"Not delivered.","requestId":"x-ok"}""")
        h.serverBarrier(ws)
        assertTrue(client.decidedRequests.value.isEmpty())
        assertEquals(ConsentResult.Sent, client.approval("s1", "x-ok", fp(client, "x-ok"), decision = "deny"))
        assertEquals(listOf("deny"), frames().map { it["decision"]!!.jsonPrimitive.content })
    }

    @Test fun aClosedRequestIsNotActionable() {
        val (client, ws) = connected()
        val shown = fp(client, "x-ok")
        ws.send(eventFrame("s1", 4, "session_request_closed", null, ""","requestId":"x-ok","outcome":"cancelled""""))
        h.serverBarrier(ws)
        assertEquals(ConsentResult.NotPending, client.approval("s1", "x-ok", shown, decision = "allow"))
        assertTrue(frames().isEmpty())
    }

    @Test fun aListDialogTakesOneListedOptionOrADismiss() {
        val (client, _) = connected()
        assertEquals(ConsentResult.InvalidChoice, answer(client, "x-list", listOf(ConsentGuard.QuestionPick(0, listOf(1), "other"))))
        assertEquals(ConsentResult.InvalidChoice, answer(client, "x-list", emptyList()))
        assertEquals(ConsentResult.InvalidChoice, answer(client, "x-list", listOf(ConsentGuard.QuestionPick(0, listOf(2), ""))))
        assertEquals(ConsentResult.Sent, answer(client, "x-list", listOf(ConsentGuard.QuestionPick(0, listOf(1), ""))))
        assertEquals("""{"answers":{"Which branch?":"dev"}}""", frames().single().answers().toString())
    }

    @Test fun aTextDialogSendsItsFieldUntrimmedWithItsLines() {
        val (client, _) = connected()
        val typed = "  first\nsecond " + "x".repeat(5_000)
        assertEquals(ConsentResult.Sent, answer(client, "x-text", listOf(ConsentGuard.QuestionPick(0, emptyList(), typed))))
        val answers = frames().single().answers()
        assertEquals(typed, answers["answers"]!!.jsonObject["Commit message"]!!.jsonPrimitive.content)
        assertEquals(typed, answers["response"]!!.jsonPrimitive.content)
    }

    @Test fun anEmptyTextAnswerIsAnAnswerAndADismissIsNone() {
        val (client, ws) = connected()
        assertEquals(ConsentResult.Sent, answer(client, "x-text", listOf(ConsentGuard.QuestionPick(0, emptyList(), ""))))
        assertEquals("""{"answers":{"Commit message":""}}""", frames().single().answers().toString())
        ws.send("""{"type":"error","message":"Not delivered.","requestId":"x-text"}""")
        h.serverBarrier(ws)
        assertEquals(ConsentResult.Sent, answer(client, "x-text", emptyList(), skipped = setOf(0)))
        assertEquals("""{"answers":{}}""", frames().single().answers().toString())
    }
}
