package com.tether.app.client

import com.tether.app.protocol.helpers.DraftForm
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** W131 (tth-3cso): the Manual / Auto row of a custom ACP agent, in a new chat, an open one, handovers and proposals. */
class AcpModesTest {

    private val row = ProviderCatalogEntry(key = "acp:mine", provider = "acp", status = "ready", models = emptyList(), profileId = "acp:mine")
    private val now = listOf(row).fromServer(201).single()
    private val old = listOf(row).fromServer(200).single()

    private fun form(mode: String): JsObj = DraftForm.INITIAL_DRAFT_FORM.put("key", JsStr("acp:mine")).put("mode", JsStr(mode)).put("cwd", JsStr("/w"))

    private fun session(mode: String?, policy: String? = null, provider: String = "acp") = AgentSession(
        id = "s", provider = provider, name = "n", cwd = "/w", status = "idle", startedAt = 0, updatedAt = 0, permissionMode = mode, approvalPolicy = policy,
    )

    private fun frame(entry: ProviderCatalogEntry, mode: String) = CreateFrame.build(form(mode), entry, DraftForm.INITIAL_USER_MODIFIED, "r")

    @Test
    fun aNewAcpChatStartsInAuto() {
        assertEquals("bypassPermissions", DraftForm.defaultModeFor(JsStr("acp")))
        val options = DraftSessionOptionsModel.of(now, form("bypassPermissions")).mode
        assertNotNull(options)
        assertEquals(listOf("default", "bypassPermissions"), options!!.options.map { it.value })
        assertEquals("bypassPermissions", options.value)
        assertNull("an older server gets no row", DraftSessionOptionsModel.of(old, form("bypassPermissions")).mode)
    }

    @Test
    fun theCreateFrameCarriesWhatTheRowShows() {
        val auto = frame(now, "bypassPermissions")
        assertEquals("bypassPermissions", auto.permissionMode)
        assertEquals("never", auto.approvalPolicy?.value)
        val manual = frame(now, "default")
        assertEquals("default", manual.permissionMode)
        assertNull(manual.approvalPolicy)
        val before = frame(old, "bypassPermissions")
        assertEquals("bypassPermissions", before.permissionMode)
        assertNull(before.approvalPolicy)
    }

    @Test
    fun aProposalOfManualSaysSoOutright() {
        val settings = Proposals.startSettings(form("default"), now, DraftForm.INITIAL_USER_MODIFIED)
        assertEquals(JsonPrimitive("default"), settings["permissionMode"])
        assertEquals(JsonNull, settings["approvalPolicy"])
    }

    @Test
    fun aProposalStartsOnTheSuggestionElseAuto() {
        fun seeded(suggestions: JsObj) = (ProposalSeed.of(suggestions, listOf(now), session(null), JsObj.EMPTY)!!.form["mode"] as JsStr).value
        fun suggest(vararg pairs: Pair<String, JsStr>) = JsObj.of("provider" to JsStr("acp"), "profileId" to JsStr("acp:mine"), *pairs)
        assertEquals("bypassPermissions", seeded(suggest()))
        assertEquals("default", seeded(suggest("permissionMode" to JsStr("default"))))
        assertEquals("bypassPermissions", seeded(suggest("approvalPolicy" to JsStr("never"))))
    }

    @Test
    fun aHandoverTakesTheSourcesAutoFromItsPolicyOnly() {
        assertEquals("bypassPermissions", HandoverDraftForm.seedFromSource(now, session("bypassPermissions", "never")).mode)
        assertEquals("default", HandoverDraftForm.seedFromSource(now, session("bypassPermissions")).mode)
        assertEquals("default", HandoverDraftForm.seedFromSource(now, session("bypassPermissions", provider = "claude")).mode)
        val successor: JsonObject = HandoverDraftForm.buildSuccessor(form("default"), now, "", "", null, "", false)
        assertEquals(JsonPrimitive("default"), successor["permissionMode"])
        assertEquals(JsonNull, successor["approvalPolicy"])
    }

    @Test
    fun anOpenChatShowsAutoFromItsPolicyAndNoModelPicker() {
        fun derive(s: AgentSession, protocol: Int) = ComposerControlsModel.derive(s, null, null, emptyList(), serverProtocol = protocol)
        val auto = derive(session("bypassPermissions", "never"), 201)
        assertEquals("bypassPermissions", auto.mode?.value)
        assertNull(auto.model)
        assertNull(auto.effort)
        assertEquals("default", derive(session("bypassPermissions"), 201).mode?.value)
        assertNull(derive(session("bypassPermissions"), 200).mode)
        fun check(protocol: Int) = SessionControlsGuard.check(session("default"), null, null, null, SessionControl.Mode("bypassPermissions"), serverProtocol = protocol)
        assertNull(check(201))
        assertEquals(ControlResult.NotOffered, check(200))
    }
}
