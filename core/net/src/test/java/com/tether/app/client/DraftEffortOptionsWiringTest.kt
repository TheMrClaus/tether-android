package com.tether.app.client

import com.tether.app.protocol.ModelVariantOption
import com.tether.app.protocol.SessionModelOption
import com.tether.app.protocol.TetherJson
import com.tether.app.protocol.helpers.DraftForm
import com.tether.app.protocol.tree.JsBool
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * ta-r5oq: the new-session Effort control is built from lib/draft-form.ts draftEffortOptions (:673-683) as
 * components/draft-composer.tsx:198 does: a leading Default row for every select state, "Default (<level>)" for a Codex
 * model that names its default (v172 `defaultEffort`), and the model-change rule of draft-form.ts:1143 (resolveReasoningEffortForModel).
 */
class DraftEffortOptionsWiringTest {
    private fun v(vararg ids: String) = ids.map { ModelVariantOption(it, it) }
    private val codex = ProviderCatalogEntry(
        "codex", "codex", "ready",
        listOf(
            SessionModelOption("gpt-a", "A", variants = v("low", "medium", "high"), defaultEffort = "medium"),
            SessionModelOption("gpt-b", "B", variants = v("low", "xhigh"), defaultEffort = "xhigh"),
            SessionModelOption("gpt-c", "C", variants = v("low", "high"), defaultEffort = "bogus"),
            SessionModelOption("gpt-d", "D", variants = listOf(ModelVariantOption("", "Auto"), ModelVariantOption("low", "low")), defaultEffort = "low"),
        ),
        label = "Codex",
    )
    private val claude = ProviderCatalogEntry(
        "claude", "claude", "ready",
        listOf(SessionModelOption("opus", "Opus", variants = v("low", "high"), defaultEffort = "low")),
        label = "Claude",
    )

    private fun form(e: ProviderCatalogEntry, model: String, effort: String = "") = DraftForm.INITIAL_DRAFT_FORM.with(
        "key" to JsStr(e.key), "model" to JsStr(model), "reasoningEffort" to JsStr(effort), "cwd" to JsStr("/w"), "mode" to JsStr("default"),
    )

    private fun labels(e: ProviderCatalogEntry, model: String, effort: String = "") =
        DraftSessionOptionsModel.of(e, form(e, model, effort)).effort!!.options.map { it.value to it.label }

    @Test fun codexLeadsWithItsNamedDefaultThenItsLevels() {
        assertEquals(listOf("" to "Default (medium)", "low" to "low", "medium" to "medium", "high" to "high"), labels(codex, "gpt-a"))
        assertEquals("Default (medium)", DraftSessionOptionsModel.of(codex, form(codex, "gpt-a")).effort!!.current!!.label)
    }

    @Test fun aDefaultThatIsNotOneOfTheLevelsOrIsNotCodexReadsPlainDefault() {
        assertEquals("" to "Default", labels(codex, "gpt-c").first())
        assertEquals("" to "Default", labels(claude, "opus").first())
    }

    @Test fun aRowThatAlreadyHasADefaultVariantIsNotGivenASecond() {
        assertEquals(listOf("" to "Auto", "low" to "low"), labels(codex, "gpt-d"))
    }

    @Test fun aModelChangeKeepsAnOfferedEffortElseFallsToDefaultOfTheNewModel() {
        var state: com.tether.app.protocol.tree.JsValue? = JsObj.of("form" to form(codex, "gpt-a", "high"), "userModified" to DraftForm.INITIAL_USER_MODIFIED)
        fun pick(model: String) {
            state = DraftForm.reduceDraftForm(state, JsObj.of("type" to JsStr("SET_MODEL_FROM_USER"), "entry" to codex.toDraftEntry(), "modelId" to JsStr(model), "preferences" to JsObj.EMPTY))
        }
        fun f() = (state as JsObj)["form"] as JsObj
        pick("gpt-b")
        assertEquals("", (f()["reasoningEffort"] as JsStr).value)
        assertEquals("Default (xhigh)", DraftSessionOptionsModel.of(codex, f()).effort!!.current!!.label)
        pick("gpt-a")
        assertEquals("Default (medium)", DraftSessionOptionsModel.of(codex, f()).effort!!.current!!.label)
    }

    @Test fun theWireFieldParsesAndReachesTheDraftEntry() {
        val m = TetherJson.decodeFromString(SessionModelOption.serializer(), """{"value":"x","variants":[{"value":"low","label":"low"}],"defaultEffort":"low"}""")
        assertEquals("low", m.defaultEffort)
        val e = codex.copy(models = listOf(m))
        assertEquals("Default (low)", DraftSessionOptionsModel.of(e, form(e, "x")).effort!!.options.first().label)
    }
}
