package com.tether.app.client

import com.tether.app.protocol.helpers.DraftForm
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import org.junit.Assert.assertEquals
import org.junit.Test

/** W131 (tth-3cso): every new chat starts in Auto; the operator's picked mode wins; existing chats keep theirs. */
class NewChatAutoDefaultTest {

    @Test
    fun aNewChatStartsInAuto() {
        assertEquals("bypassPermissions", DraftForm.defaultModeFor(JsStr("claude")))
        assertEquals("full-access", DraftForm.defaultModeFor(JsStr("codex")))
        assertEquals("bypassPermissions", DraftForm.defaultModeFor(JsStr("antigravity")))
        assertEquals("bypassPermissions", DraftForm.defaultModeFor(JsStr("opencode")))
        assertEquals("", DraftForm.defaultModeFor(JsStr("pi")))
    }

    @Test
    fun anAntigravityHandoverKeepsTheSourceChatsMode() {
        val entry = ProviderCatalogEntry(key = "antigravity", provider = "antigravity", status = "ready", models = emptyList())
        fun source(mode: String?) = AgentSession(id = "s", provider = "antigravity", name = "n", cwd = "/w", status = "idle", startedAt = 0, updatedAt = 0, permissionMode = mode)
        assertEquals("default", HandoverDraftForm.seedFromSource(entry, source(null)).mode)
        assertEquals("plan", HandoverDraftForm.seedFromSource(entry, source("plan")).mode)
    }
}
