package com.tether.app.protocol.fold

import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsNull
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.arr
import com.tether.app.protocol.tree.js
import com.tether.app.protocol.tree.obj
import com.tether.app.protocol.tree.str

// v194 (tth-npv; events.ts session_approval_request .. session_question_answered): a request a Pi extension raises between turns. No turn
// owns it: it is journaled with turnId null and held on the session until `session_request_closed`.

private const val ANSWERED_SESSION_QUESTIONS_LIMIT = 20

internal fun foldSessionRequest(state: JsObj, event: JsObj, type: String): JsObj = when (type) {
    "session_approval_request", "session_question_request" -> foldSessionRequestOpened(state, event, type)
    "session_request_closed" -> foldSessionRequestClosed(state, event)
    "session_question_answered" -> foldSessionQuestionAnswered(state, event)
    else -> state
}

private fun foldSessionRequestOpened(state: JsObj, event: JsObj, type: String): JsObj {
    val requestId = event["requestId"]
    if (!truthy(requestId)) return state
    var request = JsObj.of("requestId" to requestId!!)
    request = if (type == "session_approval_request") {
        var out = request.put("kind", js("approval"))
        event["name"]?.let { out = out.put("name", it) }
        event["input"]?.let { out = out.put("input", it) }
        out
    } else {
        val out = request.put("kind", js("question"))
        event["questions"]?.let { out.put("questions", it) } ?: out
    }
    nonNegativeFiniteNumber(event["ts"])?.let { request = request.put("createdAt", it) }
    val pending = state["pendingSessionRequests"].obj ?: JsObj.EMPTY
    return state.put("pendingSessionRequests", pending.put(jsToString(requestId), request))
}

private fun foldSessionRequestClosed(state: JsObj, event: JsObj): JsObj {
    val pending = state["pendingSessionRequests"].obj ?: return state
    val key = jsToString(event["requestId"])
    if (pending[key] == null) return state
    val rest = pending.remove(key)
    val next = state.put("status", js(deriveSessionStatus(currentTurn(state))))
    return if (rest.entries.isNotEmpty()) next.put("pendingSessionRequests", rest) else next.remove("pendingSessionRequests")
}

private fun foldSessionQuestionAnswered(state: JsObj, event: JsObj): JsObj {
    val existing = state["answeredSessionQuestions"].arr ?: JsArr.EMPTY
    val requestId = event["requestId"].str
    if (existing.any { it.obj?.get("requestId").str == requestId }) return state
    var entry = JsObj.of("items" to (event["items"].arr ?: JsArr.EMPTY))
    event["requestId"]?.let { entry = entry.put("requestId", it) }
    if (truthy(event["response"])) entry = entry.put("response", event["response"]!!)
    nonNegativeFiniteNumber(event["ts"])?.let { entry = entry.put("createdAt", it) }
    entry = entry.put("afterTurnId", state["turnOrder"].arr?.lastOrNull() ?: JsNull)
    return state.put("answeredSessionQuestions", existing.add(entry).slice(-ANSWERED_SESSION_QUESTIONS_LIMIT))
}
