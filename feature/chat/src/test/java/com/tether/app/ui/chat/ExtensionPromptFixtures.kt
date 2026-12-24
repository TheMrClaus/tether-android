package com.tether.app.ui.chat

import com.tether.app.protocol.AgentEvent
import com.tether.app.protocol.reduce.evNullTurn
import com.tether.app.protocol.reduce.foldTree
import com.tether.app.protocol.reduce.freshTree
import com.tether.app.protocol.tree.JsObj
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object ExtensionPromptFixtures {
    val approval: AgentEvent = evNullTurn("session_approval_request", seq = 1, ts = 1) {
        put("requestId", "x-ok"); put("name", "Delete the build cache?"); putJsonObject("input") { put("message", "It is rebuilt on the next run.") }
    }
    val list: AgentEvent = evNullTurn("session_question_request", seq = 2, ts = 2) {
        put("requestId", "x-list")
        putJsonArray("questions") {
            addJsonObject {
                put("question", "Which branch should be kept?"); put("header", "")
                putJsonArray("options") { addJsonObject { put("label", "main") }; addJsonObject { put("label", "release/1.7") } }
            }
        }
    }
    val editor: AgentEvent = evNullTurn("session_question_request", seq = 3, ts = 3) {
        put("requestId", "x-text")
        putJsonArray("questions") {
            addJsonObject {
                put("question", "Edit the commit message"); put("header", ""); putJsonArray("options") {}
                put("multiline", true); put("prefill", "  Keep the parser entry point\n\nMove the fixtures. "); put("prefillCut", true)
            }
        }
    }

    /** A list longer than a phone's strip. */
    val longList: AgentEvent = evNullTurn("session_question_request", seq = 6, ts = 6) {
        put("requestId", "x-long")
        putJsonArray("questions") {
            addJsonObject {
                put("question", "Which branch should be kept?"); put("header", "")
                putJsonArray("options") { repeat(12) { n -> addJsonObject { put("label", "feature/$n") } } }
            }
        }
    }

    fun tree(vararg events: AgentEvent): JsObj = foldTree(freshTree(), *events)
}
