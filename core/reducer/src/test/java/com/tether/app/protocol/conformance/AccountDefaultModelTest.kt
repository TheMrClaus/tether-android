package com.tether.app.protocol.conformance

import com.tether.app.protocol.helpers.DraftForm
import com.tether.app.protocol.tree.JsCodec
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * tth-gg4y / tth-3qvf: the rows of the web's tests/codex-account-default-model.test.mjs and tests/schedule-codex-default-model.test.mjs
 * over the entries its catalog builds: an account carries `defaultModel` only when its profile declares one.
 */
class AccountDefaultModelTest {
    private fun json(text: String) = JsCodec.parse(text)

    private val live = """"models":[{"value":"gpt-6.2-sol"},{"value":"gpt-6.2-astra"}]"""
    private val work = json("""{"key":"work","provider":"codex","profileId":"work","status":"ready","defaultModel":"gpt-6.2-astra",$live}""")
    private val bare = json("""{"key":"bare","provider":"codex","profileId":"bare","status":"ready",$live}""")
    private val plain = json("""{"key":"codex","provider":"codex","status":"ready","defaultModel":"gpt-6.2-sol",$live}""")

    private fun click(entry: com.tether.app.protocol.tree.JsValue, preferences: String = "null"): String {
        val state = json("""{"codexCurrent":null,"form":{"key":"","model":"","reasoningEffort":"","mode":"default","autoMode":false,"toolApproval":"ask"},"userModified":{}}""")
        val action = JsObj.of("type" to JsStr("SET_PROVIDER_FROM_USER"), "entry" to entry, "preferences" to json(preferences))
        val next = DraftForm.reduceDraftForm(state, action) as JsObj
        return ((next["form"] as JsObj)["model"] as JsStr).value
    }

    @Test
    fun anAccountWithADeclaredDefaultShowsIt() {
        assertEquals("gpt-6.2-astra", DraftForm.draftDefaultModelId(work))
        assertEquals("gpt-6.2-astra", click(work))
    }

    @Test
    fun anAccountThatDeclaresNoneAndThePlainTileShowDefault() {
        for (entry in listOf(bare, plain)) {
            assertEquals("", DraftForm.draftDefaultModelId(entry))
            assertEquals("", click(entry))
        }
    }

    @Test
    fun aRememberedOfferedModelBeatsTheDeclaredDefault() {
        assertEquals("gpt-6.2-sol", click(work, """{"providerPreferences":{"work":{"model":"gpt-6.2-sol"}}}"""))
        assertEquals("gpt-6.2-astra", click(work, """{"providerPreferences":{"work":{"model":"gpt-4-retired"}}}"""))
    }

    @Test
    fun aNewScheduleSendsOnlyADeclaredCodexDefault() {
        assertEquals("gpt-6.2-astra", DraftForm.scheduleDefaultModel(work))
        assertNull(DraftForm.scheduleDefaultModel(bare))
        assertNull(DraftForm.scheduleDefaultModel(plain))
        assertEquals("opus", DraftForm.scheduleDefaultModel(json("""{"key":"claude","provider":"claude","defaultModel":"opus","models":[{"value":"opus"}]}""")))
    }

    @Test
    fun aScheduleDropsTheEffortOnlyForAModelKnownToHaveNone() {
        val models = json("""[{"value":"haiku","supportsEffort":false},{"value":"opus"}]""")
        assertNull(DraftForm.scheduleEffortToSave("claude", models, "haiku", "high"))
        assertEquals("high", DraftForm.scheduleEffortToSave("claude", models, "opus", "high"))
        assertEquals("high", DraftForm.scheduleEffortToSave("claude", null, "haiku", "high"))
    }
}
