package com.tether.app.ui.draft

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tether.app.client.ProviderCatalogEntry
import com.tether.app.protocol.ModelVariantOption
import com.tether.app.protocol.SessionModelOption
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.chat.ProposalOptionsRequest
import com.tether.app.ui.prefs.UiPrefs
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The card's form when the base rows are in before the server's catalog: seeded again once the catalog is live. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ProposalFormSyncTest {
    @get:Rule val tmp = TemporaryFolder()
    @get:Rule val rule = createComposeRule()
    private val job = Job()

    @After fun closeStore() = runBlocking { job.cancel() }

    private val client = DraftTestClient().also { it.providerCatalogLive.value = false }

    private fun show(provider: String = "claude", profileId: String? = "work", suggestions: JsObj = JsObj.EMPTY): ShellProposalOptionsHost {
        client.sessions.value = listOf(
            AgentSession(id = "s1", provider = provider, name = "Billing", cwd = "/srv/ws/a", status = "idle", startedAt = 1, updatedAt = 1, profileId = profileId),
        )
        val prefs = UiPrefs.on(PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(tmp.root, "ui.preferences_pb") })
        val host = ShellProposalOptionsHost(TetherViewModel(client), prefs)
        val request = ProposalOptionsRequest("p1", "s1", suggestions, emptyList(), null, true) {}
        rule.setContent { host.Settle(request) }
        rule.waitForIdle()
        return host
    }

    private fun goLive(entries: List<ProviderCatalogEntry> = DraftFixtures.catalog) {
        rule.runOnIdle { client.push(entries) }
        rule.waitForIdle()
    }

    private fun ShellProposalOptionsHost.value(field: String) = (modelFor("p1").state.value.form[field] as? JsStr)?.value

    @Test fun anAccountCardSeededFromTheBaseRowsTakesTheProposedAccountWhenTheCatalogGoesLive() {
        val host = show()
        assertEquals("the base rows have no accounts", "claude", host.value("key"))

        goLive()

        assertEquals("work", host.value("key"))
        assertEquals("work", host.seeds["p1"]?.key)
    }

    @Test fun whatHeAlreadyChangedStaysWhenTheCatalogGoesLive() {
        val host = show()
        rule.runOnIdle {
            host.modelFor("p1").setCwd("/srv/ws/mine")
            host.modelFor("p1").selectEffort("high")
        }
        rule.waitForIdle()

        goLive()

        assertEquals("/srv/ws/mine", host.value("cwd"))
        assertEquals("high", host.value("reasoningEffort"))
        assertEquals("the account he did not touch is the proposed one", "work", host.value("key"))
    }

    @Test fun aHarnessHePickedStaysWhenTheCatalogGoesLive() {
        val host = show()
        rule.runOnIdle { host.modelFor("p1").selectProvider("codex") }
        rule.waitForIdle()

        goLive()

        assertEquals("codex", host.value("key"))
    }

    @Test fun aLiveRowStillLoadingIsSeededAgainWhenItsModelsArrive() {
        fun codex(status: String, models: List<SessionModelOption>) =
            DraftFixtures.catalog.map { if (it.key == "codex") it.copy(status = status, models = models) else it }
        client.push(codex("loading", emptyList()))
        val host = show(provider = "codex", profileId = null, suggestions = JsObj.of("model" to JsStr("m1"), "reasoningEffort" to JsStr("high")))
        rule.runOnIdle { host.modelFor("p1").setCwd("/srv/ws/mine") }
        rule.waitForIdle()

        goLive(codex("ready", listOf(SessionModelOption("m1", "Model 1", variants = listOf(ModelVariantOption("high"), ModelVariantOption("low"))))))

        assertEquals("high", host.value("reasoningEffort"))
        assertEquals("/srv/ws/mine", host.value("cwd"))
    }

    @Test fun aCardWhoseHarnessIsOnlyInTheCatalogGetsOptionsWhenItGoesLive() {
        val host = show(provider = "acp", profileId = "helper")

        goLive(DraftFixtures.catalog + ProviderCatalogEntry("helper", "acp", "ready", emptyList(), label = "Helper", profileId = "helper"))

        assertTrue(host.offersOptions("p1"))
        assertEquals("helper", host.value("key"))
    }
}
