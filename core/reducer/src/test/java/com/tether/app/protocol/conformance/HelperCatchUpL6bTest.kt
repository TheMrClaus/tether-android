package com.tether.app.protocol.conformance

import com.tether.app.protocol.helpers.DraftForm
import com.tether.app.protocol.helpers.ModelPicker
import com.tether.app.protocol.helpers.PanelWidths
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** L6b-1: the helper catch-up to web 83ac0ea5 that the vendored tables do not pin on their own. */
class HelperCatchUpL6bTest {
    private fun json(text: String) = JsCodec.parse(text)

    private val claude = json("""{"key":"claude","provider":"claude","defaultModel":"claude-sonnet","models":[{"value":"claude-sonnet"},{"value":"claude-opus"}]}""")
    private val codex = json("""{"key":"codex","provider":"codex","defaultModel":"gpt-5.6-sol","models":[{"value":"gpt-5.6-sol"}]}""")

    // lib/draft-form.ts:617
    @Test
    fun aCodexDraftShowsDefaultButOtherProvidersShowTheirAppliedDefault() {
        assertEquals("", DraftForm.draftDefaultModelId(codex))
        assertEquals("claude-sonnet", DraftForm.draftDefaultModelId(claude))
    }

    // lib/draft-form.ts:1114 (SET_PROVIDER_AND_MODEL_FROM_USER falls back to draftDefaultModelId)
    @Test
    fun anUnlistedModelPickOnCodexLeavesTheFormOnDefault() {
        val state = json("""{"codexCurrent":null,"form":{"key":"claude","model":"x","reasoningEffort":"","mode":"default","autoMode":false,"toolApproval":"ask"},"userModified":{}}""")
        val action = JsObj.of("type" to JsStr("SET_PROVIDER_AND_MODEL_FROM_USER"), "entry" to codex, "modelId" to JsStr("not-listed"), "preferences" to json("null"))
        val form = (DraftForm.reduceDraftForm(state, action) as JsObj)["form"] as JsObj
        assertEquals("", (form["model"] as JsStr).value)
    }

    // lib/draft-form.ts:1096 (SET_PROVIDER_FROM_USER: modelShown) — a Claude default that is shown is also sent
    @Test
    fun switchingToClaudeMarksItsShownDefaultModelAsSent() {
        val state = json("""{"codexCurrent":null,"form":{"key":"","model":"","reasoningEffort":"","mode":"default","autoMode":false,"toolApproval":"ask"},"userModified":{}}""")
        val action = JsObj.of("type" to JsStr("SET_PROVIDER_FROM_USER"), "entry" to claude, "preferences" to json("null"))
        val next = DraftForm.reduceDraftForm(state, action) as JsObj
        assertEquals("claude-sonnet", ((next["form"] as JsObj)["model"] as JsStr).value)
        assertEquals("true", JsCodec.canonical(((next["userModified"] as JsObj)["model"])!!))
    }

    // lib/draft-form.ts:1051 rememberedPicksSent
    @Test
    fun resolveMarksARememberedModelSentOnceTheCatalogLands() {
        val state = json("""{"codexCurrent":null,"form":{"key":"claude","model":"","reasoningEffort":"","mode":"default","autoMode":false,"toolApproval":"ask"},"userModified":{"key":true}}""")
        val action = JsObj.of(
            "type" to JsStr("RESOLVE"),
            "entries" to json("[${JsCodec.canonical(claude)}]"),
            "preferences" to json("""{"providerKey":"claude","providerPreferences":{"claude":{"model":"claude-opus"}}}"""),
            "initial" to json("{}"),
        )
        // key is user-modified, model is not: resolve() lands on the remembered pick, which the form now shows and so sends.
        val next = DraftForm.reduceDraftForm(state, action) as JsObj
        assertEquals("""{"key":true,"model":true,"reasoningEffort":false}""", JsCodec.canonical(next["userModified"]!!))
        // an initial model (a seeded draft) is not a remembered pick: nothing is marked
        val seeded = JsObj.of(
            "type" to JsStr("RESOLVE"),
            "entries" to action["entries"],
            "preferences" to action["preferences"],
            "initial" to json("""{"model":"claude-sonnet"}"""),
        )
        val after = DraftForm.reduceDraftForm(state, seeded) as JsObj
        assertEquals("""{"key":true}""", JsCodec.canonical(after["userModified"]!!))
    }

    // lib/model-picker.ts:628
    @Test
    fun opus45CarriesItsRetirementDateNotAReviewDate() {
        val row = ModelPicker.CLAUDE_MODEL_CATALOG.first { it.value == "claude-opus-4-5" }
        assertEquals("2027-01-22", row.retiresOn)
        assertNull(row.reviewAfter)
    }

    // lib/panel-widths.ts: the docked browser and side-chat columns
    @Test
    fun browserAndSideChatColumnsHaveTheirLimitsAndVars() {
        assertEquals("--browser-width", PanelWidths.PANEL_WIDTH_VARS["browser"])
        assertEquals("--side-chat-width", PanelWidths.PANEL_WIDTH_VARS["side-chat"])
        val env = json("""{"rootFontSize":16,"viewportWidth":1600}""")
        assertEquals("""{"max":800,"min":320}""", JsCodec.canonical(PanelWidths.panelWidthBounds(JsStr("browser"), env)))
        assertEquals("""{"max":640,"min":352}""", JsCodec.canonical(PanelWidths.panelWidthBounds(JsStr("side-chat"), env)))
    }

    // ta-mcdw: lib/draft-form.ts:75 defaultModeFor antigravity
    @Test
    fun anAntigravityDraftStartsOnDefaultMode() {
        // owner 12-19: Android defaults agy to Auto (web: "default").
        assertEquals("bypassPermissions", DraftForm.defaultModeFor(JsStr("antigravity")))
        assertEquals("", DraftForm.defaultModeFor(JsStr("pi")))
    }

    // ta-mcdw: lib/draft-form.ts:660-683 Codex defaultEffort + draftEffortOptions
    private val effortModels = json(
        """[{"value":"m","variants":[{"value":"low","label":"Low"},{"value":"high","label":"High"}],"defaultEffort":"high"},""" +
            """{"value":"n","variants":[{"value":"low","label":"Low"}],"defaultEffort":"nope"},""" +
            """{"value":"o","variants":[{"value":"","label":"Auto"},{"value":"low","label":"Low"}],"defaultEffort":"low"}]""",
    )

    @Test
    fun aCodexModelNamesItsDefaultEffortLevelAndTheOptionsLeadWithIt() {
        val named = DraftForm.draftEffortState("codex", effortModels, "m")
        assertEquals("high", (named as DraftForm.EffortState.Levels).defaultEffort)
        assertEquals(
            listOf(DraftForm.EffortOption("", "Default (high)"), DraftForm.EffortOption("low", "Low"), DraftForm.EffortOption("high", "High")),
            DraftForm.draftEffortOptions(named, ""),
        )
        // a name that is not one of its levels, and any other provider, read plain Default
        assertNull((DraftForm.draftEffortState("codex", effortModels, "n") as DraftForm.EffortState.Levels).defaultEffort)
        assertNull((DraftForm.draftEffortState("claude", effortModels, "m") as DraftForm.EffortState.Levels).defaultEffort)
        assertEquals("Default", DraftForm.draftEffortOptions(DraftForm.draftEffortState("claude", effortModels, "m"), "").first().label)
        // a row that already has the "" level is returned as is
        assertEquals(listOf("", "low"), DraftForm.draftEffortOptions(DraftForm.draftEffortState("codex", effortModels, "o"), "").map { it.value })
        // a gap keeps a remembered level selectable below Default
        val gap = DraftForm.draftEffortState("claude", json("""[{"value":"x"}]"""), "x")
        assertEquals(listOf(DraftForm.EffortOption("", "Default"), DraftForm.EffortOption("xhigh", "xhigh")), DraftForm.draftEffortOptions(gap, "xhigh"))
        assertEquals(emptyList<DraftForm.EffortOption>(), DraftForm.draftEffortOptions(DraftForm.EffortState.Absent, "x"))
    }
}
