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

    private fun prefs(mode: String, picked: Boolean = false): JsObj {
        val row = JsObj.of("mode" to JsStr(mode))
        return if (picked) row.put("modePicked", JsBool.TRUE) else row
    }

    private fun remembered(provider: String, row: JsObj) = DraftForm.rememberedModeFor(JsStr(provider), row)

    @Test
    fun aNewChatStartsInAuto() {
        assertEquals("bypassPermissions", DraftForm.defaultModeFor(JsStr("claude")))
        assertEquals("full-access", DraftForm.defaultModeFor(JsStr("codex")))
        assertEquals("bypassPermissions", DraftForm.defaultModeFor(JsStr("antigravity")))
        assertEquals("bypassPermissions", DraftForm.defaultModeFor(JsStr("opencode")))
        assertEquals("", DraftForm.defaultModeFor(JsStr("pi")))
    }

    @Test
    fun anOldStoredDefaultIsNotAPickButALaterOneIs() {
        for (provider in listOf("codex", "antigravity", "opencode")) {
            assertEquals(provider, "", remembered(provider, prefs("default")))
            assertEquals(provider, "default", remembered(provider, prefs("default", picked = true)))
            assertEquals(provider, "plan", remembered(provider, prefs("plan")))
        }
        assertEquals("default", remembered("claude", prefs("default")))
    }

    @Test
    fun aStoredPickOfDefaultIsMarkedAndAnyOtherPickDropsTheMark() {
        fun stored(prefs: JsObj, mode: String) = DraftForm.mergeDraftPreferences(prefs, JsStr("codex"), JsObj.of("mode" to JsStr(mode)))
        fun row(all: JsObj) = (all["providerPreferences"] as JsObj)["codex"] as JsObj
        val first = stored(JsObj.EMPTY, "default")
        assertEquals(JsBool.TRUE, row(first)["modePicked"])
        assertEquals(null, row(stored(first, "full-access"))["modePicked"])
    }

    @Test
    fun anAntigravityHandoverKeepsTheSourceChatsMode() {
        val entry = ProviderCatalogEntry(key = "antigravity", provider = "antigravity", status = "ready", models = emptyList())
        fun source(mode: String?) = AgentSession(id = "s", provider = "antigravity", name = "n", cwd = "/w", status = "idle", startedAt = 0, updatedAt = 0, permissionMode = mode)
        assertEquals("default", HandoverDraftForm.seedFromSource(entry, source(null)).mode)
        assertEquals("plan", HandoverDraftForm.seedFromSource(entry, source("plan")).mode)
    }
}
