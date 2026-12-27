package com.tether.app.ui.overview

import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tether.app.client.ConnectionState
import com.tether.app.client.ConsentGuard
import com.tether.app.client.ConsentResult
import com.tether.app.client.LoginResult
import com.tether.app.client.PairResult
import com.tether.app.client.TetherClient
import com.tether.app.protocol.Attachment
import com.tether.app.protocol.GrantedPermissions
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.DirectoryListing
import com.tether.app.protocol.model.HistorySession
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.protocol.model.SessionProjection
import com.tether.app.protocol.overview.OverviewClientState
import com.tether.app.protocol.overview.OverviewSubscription
import com.tether.app.protocol.tree.JsObj
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.semantics.getOrNull
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T15.2: the Overview hands off and never acts. Its buttons call the shell's handlers with the
 * right ids; [OverviewHost] subscribes while shown and started, re-subscribes on a filter change
 * (page 0), unsubscribes on ON_STOP and on leaving; and the client sees NOTHING else from it: no
 * attach, mark-seen, approval, answer, send or anything an agent would act on.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h2600dp-420dpi")
class OverviewBehaviourTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theButtonsHandOffWithTheRightIds() {
        val calls = mutableListOf<String>()
        val actions = OverviewActions(
            onOpenSession = { calls += "open:$it" },
            onReviewRequest = { s, r -> calls += "review:$s:$r" },
            onNewSession = { calls += "new" },
            onOpenEventLog = { calls += "log" },
        )
        rule.setContent { OverviewUnderTest(TetherSkin.Studio, OverviewFixtures.populated, actions = actions) }
        // P8D-FIX2 (E8): the banner lists s-sync's one request, so its card is gone; the banner's own Review is the path.
        rule.onNodeWithTag(OverviewTags.reviewPending("s-sync", "r-1")).performScrollTo().performClick()
        // P8D-FIX3: the whole card is the button (the "Open" label is decoration), so the card tag is the click.
        rule.onNodeWithTag(OverviewTags.card("s-proto")).performScrollTo().performClick()
        rule.onNodeWithTag(OverviewTags.activityRow(OverviewFixtures.activity[2].id)).performScrollTo().performClick()
        // D3-34: the page head has no New key (the app bar's "+ New" is the one).
        rule.onNodeWithTag(OverviewTags.NewSession).assertDoesNotExist()
        assertEquals(listOf("review:s-sync:r-1", "open:s-proto", "open:s-game"), calls)
    }

    /** P8D-FIX3 (verifier r3): the capped fixture keeps the waiting card; its Review request reports the request id. */
    @Test fun theWaitingCardsReviewRequestHandsOffItsRequestId() {
        val calls = mutableListOf<String>()
        val actions = OverviewActions(onReviewRequest = { s, r -> calls += "review:$s:$r" })
        rule.setContent { OverviewUnderTest(TetherSkin.Studio, OverviewFixtures.populatedCapped, actions = actions) }
        rule.onNodeWithTag(OverviewTags.review("s-sync")).performScrollTo().performClick()
        assertEquals(listOf("review:s-sync:r-1"), calls)
    }

    @Test fun aSessionCardIsOneButtonNamedByItsTitleAndOpen() {
        rule.setContent { OverviewUnderTest(TetherSkin.Studio, OverviewFixtures.clear) }
        val node = rule.onNodeWithTag(OverviewTags.card("s-proto")).fetchSemanticsNode()
        assertEquals(androidx.compose.ui.semantics.Role.Button, node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Role))
        val name = node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
        org.junit.Assert.assertTrue("name: $name", name.contains("Open") && name.contains("Protocol compatibility"))
    }

    @Test fun aStatusTabIsAFilterChoice() {
        var choice by mutableStateOf(OverviewChoice())
        rule.setContent { OverviewUnderTest(TetherSkin.Studio, OverviewFixtures.populated, choice = choice, onChoice = { choice = it }) }
        rule.onNodeWithTag(OverviewTags.tab(StatusTab.Waiting)).performClick()
        assertEquals(OverviewChoice(status = StatusTab.Waiting), choice)
    }

    /** W127-A8: the longer Portuguese counts wrap on a phone; no line may start with the "·" separator. */
    @Test
    fun aWrappedCountsLineNeverStartsWithTheSeparator() {
        com.tether.app.protocol.i18n.I18n.use("pt-BR") {
            rule.setContent { OverviewUnderTest(TetherSkin.Studio, OverviewFixtures.populated) }
            rule.waitForIdle()
            val line = rule.onNodeWithTag(OverviewTags.Counts, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val dots = rule.onAllNodesWithTag(OverviewTags.CountsSeparator, useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }
            assertEquals(2, dots.size)
            assertTrue("the counts must wrap for this to prove anything", line.height > dots.first().height * 1.5f)
            for (dot in dots) assertTrue("a line starts with the separator: $dot in $line", dot.left > line.left)
        }
    }

    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    @Test fun theHostSubscribesOnlyWhileShownAndStartedAndDoesNothingElse() {
        val client = RecordingClient()
        val owner = Owner().apply { registry.currentState = Lifecycle.State.RESUMED }
        var shown by mutableStateOf(true)
        var choice by mutableStateOf(OverviewChoice())
        rule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                TetherTheme(choiceFor(TetherSkin.Studio)) {
                    if (shown) OverviewHost(client, choice, { choice = it }, OverviewActions())
                }
            }
        }
        rule.waitForIdle()
        assertEquals(listOf("subscribe:{}:0"), client.calls)
        // A filter re-subscribes from the first page. (m03: the chip row is one scrolling line, so Ready is scrolled to; old: clicked in place.)
        rule.onNodeWithTag(OverviewTags.tab(StatusTab.Ready)).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("subscribe:{\"statuses\":[\"ready\"]}:0", client.calls.last())
        // ON_STOP (the app went to the background): one unsubscribe. ON_START: subscribe again.
        rule.runOnIdle { owner.registry.currentState = Lifecycle.State.CREATED }
        rule.waitForIdle()
        assertEquals("unsubscribe", client.calls.last())
        rule.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        rule.waitForIdle()
        assertEquals("subscribe:{\"statuses\":[\"ready\"]}:0", client.calls.last())
        // Leaving the Overview: one unsubscribe.
        shown = false
        rule.waitForIdle()
        assertEquals("unsubscribe", client.calls.last())
        assertEquals("nothing but the feed's own two frames", emptyList<String>(), client.calls.filterNot { it.startsWith("subscribe:") || it == "unsubscribe" })
        assertEquals(5, client.calls.size)
    }

    /**
     * ta-i2fe (3): a write goes to the origin of the socket the shown data came on. A frame from A still shown
     * after the console switched to B sends nothing to B.
     */
    @Test fun aWriteFromDataOfTheServerBeforeASwitchSendsNothing() {
        val client = RecordingClient().apply {
            serverUrl.value = "https://b.test"
            state.value = ClientIpFixtures.withConsole(ClientIpFixtures.ask).copy(origin = "https://a.test:443")
        }
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.Studio)) { OverviewHost(client, OverviewChoice(), { }, OverviewActions()) }
        }
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(emptyList<String>(), client.writes)
        rule.onNodeWithTag(ClientIpTags.Note).assertTextEquals(com.tether.app.client.NodeRegistryRules.NOT_SENT_MESSAGE)
        // The control: once B's own frame is shown, the write goes to B.
        client.state.value = client.state.value.copy(origin = "https://b.test:443")
        rule.waitForIdle()
        rule.onNodeWithTag(ClientIpTags.Skip).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("https://b.test:443"), client.writes)
    }
}

/** A client that records every call the Overview could make; only the overview two may appear. */
private class RecordingClient : TetherClient {
    val calls = mutableListOf<String>()
    val state = MutableStateFlow(OverviewFixtures.populated)
    override val overview: StateFlow<OverviewClientState> get() = state
    override val serverUrl = MutableStateFlow<String?>(null)
    val writes = mutableListOf<String>()
    override fun setServerSettings(patch: kotlinx.serialization.json.JsonObject, origin: String): Boolean { writes += origin; return true }
    override fun subscribeOverview(subscription: OverviewSubscription): Boolean {
        calls += "subscribe:${subscription.filters?.toJsonObject()}:${subscription.page}"
        return true
    }
    override fun unsubscribeOverview() {
        calls += "unsubscribe"
    }
    override fun markSeen(historyId: String, seenAt: Long): Boolean { calls += "mark-seen:$historyId"; return true }

    override val connection: StateFlow<ConnectionState> = MutableStateFlow(ConnectionState.Connected)
    override val sessions: StateFlow<List<AgentSession>> = MutableStateFlow(emptyList())
    override val providers: StateFlow<List<ProviderInfo>> = MutableStateFlow(emptyList())
    override val workspaceRoot: StateFlow<String?> = MutableStateFlow(null)
    override val projections: StateFlow<Map<String, SessionProjection>> = MutableStateFlow(emptyMap())
    override val projectionTrees: StateFlow<Map<String, JsObj>> = MutableStateFlow(emptyMap())
    override val histories: StateFlow<List<HistorySession>> = MutableStateFlow(emptyList())
    override val directories: StateFlow<DirectoryListing?> = MutableStateFlow(null)
    override val sessionControls: StateFlow<Map<String, ServerMessage.SessionControls>> = MutableStateFlow(emptyMap())
    override val errors: SharedFlow<String> = MutableSharedFlow()
    override val configured: StateFlow<Boolean> = MutableStateFlow(true)
    override val trimmedBefore: StateFlow<Map<String, Int>> = MutableStateFlow(emptyMap())
    override val liveSessions: StateFlow<Set<String>> = MutableStateFlow(emptySet())
    override val reportsFreshness: Boolean = false
    override val consentOrigin: StateFlow<String?> = MutableStateFlow(null)
    override val decidedRequests: StateFlow<Set<String>> = MutableStateFlow(emptySet())
    override suspend fun login(baseUrl: String, password: String, username: String): LoginResult = error("unused")
    override suspend fun pair(baseUrl: String, code: String, label: String): PairResult = error("unused")
    override fun start() { calls += "start" }
    override fun stop() { calls += "stop" }
    override fun attach(sessionId: String) { calls += "attach:$sessionId" }
    override fun send(sessionId: String, text: String, attachments: List<Attachment>) { calls += "send" }
    override fun queueAdd(sessionId: String, text: String) { calls += "queue-add" }
    override fun queueEdit(sessionId: String, queueId: String, text: String) { calls += "queue-edit" }
    override fun queueRemove(sessionId: String, queueId: String) { calls += "queue-remove" }
    override fun approval(sessionId: String, requestId: String, expectedFingerprint: String, choiceId: String?, decision: String?, grantedPermissions: GrantedPermissions?): ConsentResult {
        calls += "approval"
        return ConsentResult.Sent
    }
    override fun answerQuestion(sessionId: String, requestId: String, expectedFingerprint: String, picks: List<ConsentGuard.QuestionPick>, skipped: Set<Int>): ConsentResult {
        calls += "question"
        return ConsentResult.Sent
    }
    override fun resumeHistory(historyId: String, cwd: String) { calls += "resume" }
    override fun discover(cwd: String) { calls += "discover" }
    override fun browse(cwd: String?) { calls += "browse" }
    override fun requestSessionControls(sessionId: String) { calls += "session-controls" }
    override fun pin(sessionId: String, pinned: Boolean) { calls += "pin" }
    override fun rename(sessionId: String, name: String) { calls += "rename" }
    override fun archive(sessionId: String) { calls += "archive" }
    override fun kill(sessionId: String, expectedOrigin: String?) { calls += "kill" }
    override fun reconnectIfIdle() = Unit
    override fun setAppForeground(foreground: Boolean) = Unit
    override fun retryConnection() = Unit
}
