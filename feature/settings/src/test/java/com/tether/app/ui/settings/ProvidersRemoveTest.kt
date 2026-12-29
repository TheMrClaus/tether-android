package com.tether.app.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.tether.app.client.ProviderCliInstallJob
import com.tether.app.client.ProviderCliJson
import com.tether.app.client.ProviderCliOverview
import com.tether.app.client.ProviderCliRemaining
import com.tether.app.client.ProviderCliRemove
import com.tether.app.client.ProviderCliRemoveAck
import com.tether.app.client.ProviderCliSource
import com.tether.app.client.SecurityResult
import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val AT = ServerFixtures.ORIGIN

private fun remove(kind: String, identity: String = "one", command: String? = "npm rm -g codex", blocker: String? = null, running: Int = 0) =
    """"remove":{"kind":"$kind","location":"/opt/codex","files":["/opt/codex/bin"],"command":${command?.let { "\"$it\"" }},
    ${blocker?.let { "\"blocker\":\"$it\"," }.orEmpty()}"version":"1.0","identity":"$identity","runningChats":$running}"""

private fun codex(extra: String): ProviderCliOverview = ProviderCliJson.overview(
    Json.parseToJsonElement(
        """{"providers":[{"id":"codex","label":"Codex CLI","lastCheckedAt":1,"detected":{"found":true,"source":"path","version":"1.0"}${if (extra.isEmpty()) "" else ",$extra"}}]}""",
    ).jsonObject,
)!!

private val NONE = ProviderCliJson.overview(Json.parseToJsonElement("""{"providers":[]}""").jsonObject)!!

private fun job(phase: String, path: String? = null, source: String = "path", unverified: Boolean = false, reason: String? = null) =
    ProviderCliInstallJob(
        "gemini", "remove", phase, 1, 2, 0, reason, emptyList(),
        remaining = path?.let { ProviderCliRemaining(it, source) }, unverified = unverified,
    )

private class Remover(var view: ProviderCliOverview) : ProviderCliSource by ProviderCliSource.Unavailable {
    val sent = mutableListOf<ProviderCliRemove>()
    var reads = 0
    var after: ProviderCliOverview? = null
    var answer: SecurityResult<ProviderCliRemoveAck> = SecurityResult.Ok(ProviderCliRemoveAck(true, null, null, null), AT, null)
    var jobs = mutableListOf<ProviderCliInstallJob>()
    /** The overview reads get no answer. */
    var down = false
    /** The server goes unreachable with the removal. */
    var downAfter = false
    override suspend fun overview(origin: String, forceRefresh: Boolean): SecurityResult<ProviderCliOverview> {
        reads++
        return if (down) SecurityResult.Unavailable(null, AT) else SecurityResult.Ok(view, AT, null)
    }
    override suspend fun remove(origin: String, provider: String, info: ProviderCliRemove): SecurityResult<ProviderCliRemoveAck> {
        sent += info
        after?.let { view = it }
        if (downAfter) down = true
        return answer
    }
    override suspend fun installJob(origin: String, provider: String): SecurityResult<ProviderCliInstallJob> =
        SecurityResult.Ok(if (jobs.size > 1) jobs.removeAt(0) else jobs.single(), AT, null)
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProvidersRemoveControllerTest {
    private val source = Remover(codex(remove("npm")))

    private fun kotlinx.coroutines.test.TestScope.loaded(): ProviderCliController =
        ProviderCliController(source, AT, backgroundScope).also {
            it.setVisible(true)
            it.load()
            runCurrent()
        }

    private fun ProviderCliController.shown() = overview!!.providers.single().remove!!

    @Test fun aDoublePressSendsOneRemoval() = runTest {
        val c = loaded()
        val info = c.shown()
        c.remove("codex", info)
        c.remove("codex", info)
        runCurrent()
        assertEquals(1, source.sent.size)
    }

    @Test fun noAnswerReadsTheOverviewAndNeverSendsAgain() = runTest {
        source.answer = SecurityResult.Unavailable(null, AT)
        val c = loaded()
        c.remove("codex", c.shown())
        runCurrent()
        advanceTimeBy(120_000)
        runCurrent()
        assertEquals(1, source.sent.size)
        assertEquals(2, source.reads)
        assertEquals("Could not remove it.", c.error)
    }

    @Test fun noAnswerWithARunningRemovalIsNotAnError() = runTest {
        source.answer = SecurityResult.Unavailable(null, AT)
        source.after = codex(remove("npm") + ""","installJob":{"action":"remove","phase":"running"}""")
        val c = loaded()
        c.remove("codex", c.shown())
        runCurrent()
        assertNull(c.error)
        assertEquals(1, source.sent.size)
    }

    @Test fun aChangedCopyIsReadAgainAndConfirmedWithTheNewValues() = runTest {
        source.answer = SecurityResult.Ok(ProviderCliRemoveAck(false, ProviderCliRemoveAck.CHANGED, "Changed.", null), AT, null)
        source.after = codex(remove("npm", identity = "two"))
        val c = loaded()
        c.openRemoval("codex")
        runCurrent()
        c.remove("codex", c.shown())
        runCurrent()
        assertEquals(1, source.sent.size)
        assertEquals("codex", c.removing)
        assertEquals(true, c.removalChanged)
        c.remove("codex", c.shown())
        runCurrent()
        assertEquals(listOf("one", "two"), source.sent.map { it.identity })
    }

    @Test fun anotherRefusalClosesThePanelAndSaysTheServersSentence() = runTest {
        source.answer = SecurityResult.Ok(ProviderCliRemoveAck(false, "already_installing", "Busy.", null), AT, null)
        val c = loaded()
        c.openRemoval("codex")
        runCurrent()
        c.remove("codex", c.shown())
        runCurrent()
        assertNull(c.removing)
        assertEquals("Busy.", c.error)
    }

    @Test fun openingThePanelReadsAgainFirst() = runTest {
        val c = loaded()
        c.openRemoval("codex")
        assertEquals(true, c.checkingRemoval)
        runCurrent()
        assertEquals(false, c.checkingRemoval)
        assertEquals(2, source.reads)
    }

    @Test fun manualAndBundledSendNothing() = runTest {
        for (kind in listOf("manual", "bundled")) {
            source.view = codex(remove(kind))
            val c = loaded()
            c.remove("codex", c.shown())
            runCurrent()
        }
        assertEquals(0, source.sent.size)
    }

    @Test fun aRowThatLeftTheListIsFollowedByItsJob() = runTest {
        source.view = NONE
        source.jobs = mutableListOf(job("running"), job("done"))
        val c = loaded()
        backgroundScope.launch { c.followDeparted("gemini") }
        runCurrent()
        assertEquals("running", c.departedJob?.phase)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals("done", c.departedJob?.phase)
    }
}

/** A removal whose answer was lost: only what a later read shows is said, and nothing is sent again. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProvidersRemoveLostAnswerTest {
    private val source = Remover(codex(remove("npm"))).apply { answer = SecurityResult.Unavailable(null, AT) }

    private fun row(phase: String, startedAt: Long, more: String = "") =
        codex(remove("npm") + ""","installJob":{"action":"remove","phase":"$phase","startedAt":$startedAt$more}""")

    private fun kotlinx.coroutines.test.TestScope.pressed(provider: String = "codex"): ProviderCliController =
        ProviderCliController(source, AT, backgroundScope).also {
            it.setVisible(true)
            it.load()
            runCurrent()
            it.remove(provider, it.overview!!.providers.single().remove!!)
            runCurrent()
        }

    private fun kotlinx.coroutines.test.TestScope.later() {
        advanceTimeBy(120_000)
        runCurrent()
    }

    private fun ProviderCliController.job() = overview!!.providers.single().installJob

    private fun ProviderCliController.saysOnlyTheOutcome(text: String) {
        assertNull(error)
        assertEquals(text, removeOutcomeText("Codex CLI", job()))
        assertEquals(1, source.sent.size)
    }

    @Test fun aRemovalAlreadyDoneSaysRemovedOnly() = runTest {
        source.after = row("done", 10)
        pressed().saysOnlyTheOutcome("Removed.")
    }

    @Test fun anUnverifiedRemovalSaysOnlyThat() = runTest {
        source.after = row("failed", 10, ""","unverified":true,"reason":"x"""")
        pressed().saysOnlyTheOutcome("The removal command finished, but Tether couldn’t verify the result.")
    }

    @Test fun aFailedRemovalSaysItsReasonOnly() = runTest {
        source.after = row("failed", 10, ""","reason":"It refused."""")
        pressed().saysOnlyTheOutcome("It refused.")
    }

    @Test fun aRowThatLeftWithItsRemovalIsNoError() = runTest {
        source.view = ProviderCliJson.overview(
            Json.parseToJsonElement("""{"providers":[{"id":"gemini","label":"Gemini CLI",${remove("npm")}}]}""").jsonObject,
        )!!
        source.after = NONE
        val c = pressed("gemini")
        assertNull(c.error)
        assertEquals(1, source.sent.size)
    }

    @Test fun aFailedReadSaysItIsUnknownAndReadsUntilTheOutcome() = runTest {
        source.downAfter = true
        source.after = row("done", 10)
        val c = pressed()
        assertEquals(NodesCopy.LINK_LOST, c.error)
        later()
        assertEquals(NodesCopy.LINK_LOST, c.error)
        source.down = false
        later()
        c.saysOnlyTheOutcome("Removed.")
        val reads = source.reads
        later()
        assertEquals(reads, source.reads)
    }

    @Test fun anOldFinishedRemovalDoesNotCountAsThisOne() = runTest {
        source.view = row("done", 5)
        val c = pressed()
        assertEquals("Could not remove it.", c.error)
        assertEquals(1, source.sent.size)
    }

    @Test fun anOldFinishedRemovalAfterAnOutageStaysUnknown() = runTest {
        source.view = row("done", 5)
        source.downAfter = true
        val c = pressed()
        source.down = false
        later()
        assertEquals(NodesCopy.LINK_LOST, c.error)
        assertEquals(1, source.sent.size)
    }

    @Test fun aRefusalAfterALostAnswerEndsWithAMessage() = runTest {
        source.view = row("done", 5)
        source.after = row("running", 10)
        val c = pressed()
        assertNull(c.error)
        source.view = row("done", 5)
        later()
        assertEquals(NodesCopy.LINK_LOST, c.error)
        assertEquals(1, source.sent.size)
    }

    @Test fun aCheckedRemovalThatEndsSaysOnlyItsOutcome() = runTest {
        source.after = row("running", 10)
        val c = pressed()
        source.view = row("done", 11)
        later()
        c.saysOnlyTheOutcome("Removed.")
    }

    @Test fun anAnsweredRemovalWithAFailedReadUsesItsJobAndReadsOn() = runTest {
        val running = ProviderCliInstallJob("codex", "remove", "running", 10, null, null, null, emptyList())
        source.answer = SecurityResult.Ok(ProviderCliRemoveAck(true, null, null, running), AT, null)
        source.downAfter = true
        source.after = row("done", 10)
        val c = pressed()
        assertNull(c.error)
        assertEquals("running", c.job().phase)
        source.down = false
        later()
        c.saysOnlyTheOutcome("Removed.")
    }

    @Test fun openingThePanelClearsAnOldError() = runTest {
        val c = pressed()
        assertEquals("Could not remove it.", c.error)
        c.openRemoval("codex")
        runCurrent()
        assertNull(c.error)
    }
}

class ProvidersRemoveWordsTest {
    @Test fun eachJobEndSaysItsOwnSentence() {
        assertEquals("Removed.", removeOutcomeText("Gemini CLI", job("done")))
        assertEquals("Removed. Tether found another copy at /usr/bin/gemini.", removeOutcomeText("Gemini CLI", job("done", "/usr/bin/gemini")))
        assertEquals("Removed. Tether found its bundled copy of Gemini CLI.", removeOutcomeText("Gemini CLI", job("done", "/b", "bundled")))
        assertEquals("The removal command finished, but Tether couldn’t verify the result.", removeOutcomeText("Gemini CLI", job("failed", unverified = true, reason = "x")))
        assertEquals("It refused.", removeOutcomeText("Gemini CLI", job("failed", reason = "It refused.")))
        assertNull(removeOutcomeText("Gemini CLI", job("running")))
        assertNull(removeOutcomeText("Gemini CLI", job("done").copy(action = "install")))
    }

    @Test fun inPortuguese() = I18n.use(I18n.PT_BR) {
        assertEquals("Removido.", removeOutcomeText("Gemini CLI", job("done")))
        assertEquals("Removido. O Tether encontrou outra cópia em /g.", removeOutcomeText("Gemini CLI", job("done", "/g")))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h1420dp-xhdpi")
class ProvidersRemovePanelTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(source: Remover, provider: String = "codex") {
        val c = ProviderCliController(source, AT, CoroutineScope(Dispatchers.Unconfined)).also { it.load() }
        rule.setContent {
            TetherTheme(ThemeMode.Light, VisualStyle.LiquidGlass) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ProvidersSettingsSection(ProviderCliBinding(c), provider, {}, {}, {}, ServerSettingsBinding.None, ClaudeAccountsBinding.None, narrow = true)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun count(t: String) = rule.onAllNodesWithTag(t, useUnmergedTree = true).fetchSemanticsNodes().size
    private fun says(t: String) = rule.onAllNodes(hasText(t, substring = true), useUnmergedTree = true).fetchSemanticsNodes().size
    private fun press(t: String) {
        rule.onNodeWithTag(t).performScrollTo().performClick()
        rule.waitForIdle()
    }

    private fun open(extra: String) {
        show(Remover(codex(extra)))
        press(ProviderCliTags.removeHarness("codex"))
    }

    @Test fun anOlderServerHasNoRemoveKey() {
        show(Remover(codex("")))
        assertEquals(0, count(ProviderCliTags.removeHarness("codex")))
    }

    @Test fun npmListsTheFilesAndTheCommandAndAsks() {
        open(remove("npm", running = 2))
        assertEquals(1, says("Remove Codex CLI v1.0 at /opt/codex?"))
        assertEquals(1, says("/opt/codex/bin"))
        assertEquals(1, says("npm rm -g codex"))
        assertEquals(1, says("2 chats with Codex CLI are running."))
        rule.onNodeWithTag(ProviderCliTags.removeConfirm("codex")).assertIsEnabled()
    }

    @Test fun nothingIsSentBeforeTheConfirmPress() {
        val source = Remover(codex(remove("npm")))
        show(source)
        press(ProviderCliTags.removeHarness("codex"))
        assertEquals(0, source.sent.size)
        press(ProviderCliTags.removeConfirm("codex"))
        assertEquals(1, source.sent.size)
    }

    @Test fun theRemoveKeySaysWhetherItsPanelIsOpen() {
        show(Remover(codex(remove("npm"))))
        val key = rule.onNodeWithTag(ProviderCliTags.removeHarness("codex"))
        key.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
        press(ProviderCliTags.removeHarness("codex"))
        key.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))
    }

    @Test fun filesListsNoCommand() {
        open(remove("files"))
        assertEquals(1, says("/opt/codex/bin"))
        assertEquals(0, says("npm rm -g codex"))
        assertEquals(1, count(ProviderCliTags.removeConfirm("codex")))
    }

    @Test fun manualSaysHowAndWarnsOnTheBlockerWithNoConfirm() {
        open(remove("manual", blocker = "/opt/other"))
        assertEquals(1, says("Remove this copy the way you installed it. It is at /opt/codex."))
        assertEquals(1, says("cannot confirm that /opt/other belongs to it"))
        assertEquals(1, says("npm rm -g codex"))
        assertEquals(0, count(ProviderCliTags.removeConfirm("codex")))
    }

    @Test fun bundledSaysItComesWithTether() {
        open(remove("bundled"))
        assertEquals(1, says("This copy comes with Tether and cannot be removed here."))
        assertEquals(0, count(ProviderCliTags.removeConfirm("codex")))
    }

    @Test fun aVanishedGeminiRowSaysWhatItsJobSays() {
        val source = Remover(NONE).apply { jobs = mutableListOf(job("done")) }
        show(source, "gemini")
        assertEquals(1, count(ProviderCliTags.removeOutcome("gemini")))
        assertEquals(1, says("Removed."))
    }
}
