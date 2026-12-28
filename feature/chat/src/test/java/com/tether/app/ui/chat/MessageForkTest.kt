package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ForkActions
import com.tether.app.client.ForkRefusal
import com.tether.app.client.ForkRequest
import com.tether.app.client.ForkState
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.ui.components.dialogScrim
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import java.time.ZoneOffset
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val DRAFTS = "Here are three drafts:\n\n- Reply to any agent message: the composer shows what you are answering.\n" +
    "- Fork a session from any finished turn; the original stays as it is.\n- Select text in a reply and ask about it in a side chat."
private const val DONE = "Done. The notes now read:\n\n- Reply to an agent message from its footer.\n" +
    "- Fork a session from any finished turn; the original stays as it is.\n- Ask about selected text in a side chat."

/** 2025-12-07 13:59 UTC, the plate's fork time. */
private const val FORK_AT = 1_765_115_940_000L
private const val TS = 1_765_115_880_000L

private val agentBlock = TurnBlock(blockId = "msg-1", kind = "message", text = DRAFTS, done = true)

private fun actions(forkBlocks: Map<String, String> = mapOf("t1" to "msg-1"), onFork: (String) -> Unit = {}, busy: String? = null) =
    MessageActions(onReply = { _, _, _ -> }, replyingTo = null, forkBlocks = forkBlocks, onFork = onFork, forkBusyTurn = busy)

private val source = AgentSession(id = "src", provider = "claude", name = "release-notes", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1)

private fun forkOf(throughTurnId: String) = source.copy(
    id = "fork-1",
    name = "release-notes (fork)",
    forkedFrom = buildJsonObject { put("sessionId", "src"); put("name", "release-notes"); put("throughTurnId", throughTurnId); put("at", FORK_AT) },
)

/** The forked session: the copied turn t1, then its own turn t2 (the plate's forked-390). */
private val forkedTranscript: ChatFixtures.Folded by lazy {
    ChatFixtures.fold(
        *ChatFixtures.turn("t1", "Draft three release-note bullets for the message actions work.", DRAFTS, TS),
        *ChatFixtures.turn("t2", "Try a version that leads with the side chat instead.", "Here is that order:", TS + 480_000),
    )
}

/** W110 U2 (tether v183 Fork from here): the footer key, the confirmation, a refusal in it, the origin band and the divider. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class MessageForkBehaviourTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun theForkKeyRidesTheForkBlockOnlyAndOpensTheConfirmation() {
        val forked = mutableListOf<String>()
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                CompositionLocalProvider(LocalMessageActions provides actions(onFork = { forked += it })) {
                    Column {
                        AgentBubble(agentBlock.copy(blockId = "msg-0", text = "First."), timeLabel = "13:58", copyText = "First.", turnId = "t1")
                        AgentBubble(agentBlock, timeLabel = "13:59", copyText = DRAFTS, turnId = "t1")
                    }
                }
            }
        }
        rule.onAllNodesWithTag(MESSAGE_FORK_TAG).assertCountEquals(1)
        rule.onNodeWithTag(MESSAGE_FORK_TAG).performClick()
        assertEquals(listOf("t1"), forked)
    }

    @Test
    fun eachFooterKeyOwnsItsOwn44dpTouchBox() {
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                CompositionLocalProvider(LocalMessageActions provides actions()) {
                    AgentBubble(agentBlock, timeLabel = "13:59", copyText = DRAFTS, turnId = "t1")
                }
            }
        }
        rule.waitForIdle()
        val dp = rule.density.density
        val keys = listOf(MESSAGE_FORK_TAG, MESSAGE_REPLY_TAG, MESSAGE_COPY_TAG).map { rule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        keys.forEachIndexed { i, b ->
            assertTrue("key $i touch width ${b.width / dp}dp >= 44", b.width / dp >= 44f - 0.5f)
            assertTrue("key $i touch height ${b.height / dp}dp >= 44", b.height / dp >= 44f - 0.5f)
        }
        keys.zipWithNext().forEachIndexed { i, (a, b) ->
            assertTrue("keys $i and ${i + 1} overlap by ${(a.right - b.left) / dp}dp", a.right <= b.left + 0.5f)
        }
    }

    @Test
    fun aForkInFlightTakesNoPress() {
        val forked = mutableListOf<String>()
        rule.setContent {
            ComposerHost(TetherSkin.Studio) {
                CompositionLocalProvider(LocalMessageActions provides actions(onFork = { forked += it }, busy = "t1")) {
                    AgentBubble(agentBlock, timeLabel = "13:59", copyText = DRAFTS, turnId = "t1")
                }
            }
        }
        rule.onNodeWithTag(MESSAGE_FORK_TAG).performClick()
        assertEquals(emptyList<String>(), forked)
    }

    @Test
    fun theConfirmationForksOrCancels() {
        var confirmed = 0
        var cancelled = 0
        rule.setContent { ComposerHost(TetherSkin.Studio) { ForkConfirmSheetSurface(null, { confirmed++ }, { cancelled++ }) } }
        rule.onNodeWithText(FORK_CONFIRM_TITLE).assertExists()
        rule.onNodeWithText(FORK_CONFIRM_BODY).assertExists()
        rule.onNodeWithTag(FORK_CONFIRM_GO_TAG).performClick()
        rule.onNodeWithTag(FORK_CONFIRM_CANCEL_TAG).performClick()
        assertEquals(1, confirmed)
        assertEquals(1, cancelled)
    }

    @Test
    fun aRefusalShowsItsSentenceInsteadOfTheBody() {
        val text = ForkActions.errorText("fork_turn_unavailable", null)
        rule.setContent { ComposerHost(TetherSkin.Studio) { ForkConfirmSheetSurface(text, {}, {}) } }
        rule.onNodeWithTag(FORK_CONFIRM_ERROR_TAG).assertExists()
        rule.onNodeWithText("Could not fork: on an older chat only the latest turn can be forked, while the session is idle.").assertExists()
        rule.onAllNodesWithText(FORK_CONFIRM_BODY).assertCountEquals(0)
    }

    @Test
    fun aNewerRefusalOfThisSessionReopensTheConfirmationOnce() {
        val old = ForkState(refusal = ForkRefusal("fork-src", "t0", "old", 1))
        val sheet = ForkSheetState("fork-src", seenSeq = 1)
        assertNull("a refusal older than the chat is never shown", sheet.shownTurn(old))
        sheet.open("t1", old)
        assertEquals("t1", sheet.shownTurn(ForkState(pending = ForkRequest("fork-src", "t1", "r"))))
        sheet.close(old)
        assertNull(sheet.shownTurn(old))
        val refused = ForkState(refusal = ForkRefusal("fork-src", "t1", "Could not fork: x", 2))
        assertEquals("t1", sheet.shownTurn(refused))
        assertEquals("Could not fork: x", sheet.error(refused)?.text)
        assertNull("another session's refusal is not this chat's", ForkSheetState("other", 1).shownTurn(refused))
        sheet.close(refused)
        assertNull(sheet.shownTurn(refused))
    }

    @Test
    fun aForkShowsItsOriginBandAndTheForkedHereDivider() {
        val opened = mutableListOf<String>()
        val lineage = forkLineageOf(forkOf("t1"), forkedTranscript.projection, listOf(source), ZoneOffset.UTC)
        transcript(lineage) { opened += it }
        // The taller bubbles (R1/R2 heads) push the band off the first screenful: scroll to each row before asserting it.
        rule.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasTestTag(FORK_ORIGIN_TAG))
        rule.onNodeWithTag(FORK_ORIGIN_TAG).assertExists()
        rule.onNodeWithText("Forked from ").assertExists()
        rule.onNodeWithText(FORK_ORIGIN_SUB).assertExists()
        rule.onNodeWithText("Dec 7, 13:59").assertExists()
        rule.onNodeWithTag(FORK_ORIGIN_LINK_TAG).performClick()
        assertEquals(listOf("src"), opened)
        rule.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasTestTag(FORK_DIVIDER_TAG))
        rule.onNodeWithTag(FORK_DIVIDER_TAG).assertExists()
        rule.onNodeWithContentDescription(FORK_DIVIDER_LABEL).assertExists()
    }

    @Test
    fun theOriginLinkHasA44dpTouchBoxThatOverflowsItsLine() {
        val opened = mutableListOf<String>()
        val origin = forkLineageOf(forkOf("t1"), forkedTranscript.projection, listOf(source), ZoneOffset.UTC)!!.origin!!
        rule.setContent {
            ChatHost(TetherSkin.Studio) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ForkOriginBand(origin, { opened += it }, Modifier.testTag("linked"))
                    ForkOriginBand(ForkOriginView(origin.lead, origin.name, null, origin.time, origin.tail), {}, Modifier.testTag("words"))
                }
            }
        }
        rule.waitForIdle()
        val dp = rule.density.density
        val link = rule.onNodeWithTag(FORK_ORIGIN_LINK_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("link touch width ${link.width / dp}dp >= 44", link.width / dp >= 44f - 0.5f)
        assertTrue("link touch height ${link.height / dp}dp >= 44", link.height / dp >= 44f - 0.5f)
        val linked = rule.onNodeWithTag("linked").fetchSemanticsNode().boundsInRoot
        val words = rule.onNodeWithTag("words").fetchSemanticsNode().boundsInRoot
        assertEquals("the link's touch box adds no height to the band", words.height / dp, linked.height / dp, 0.5f)
        // Presses 3dp inside the touch box's top and bottom edges, well off the name's own 18dp line, open the source.
        rule.onNodeWithTag(FORK_ORIGIN_LINK_TAG).performTouchInput { click(Offset(centerX, 3f * dp)) }
        rule.onNodeWithTag(FORK_ORIGIN_LINK_TAG).performTouchInput { click(Offset(centerX, height - 3f * dp)) }
        assertEquals(listOf("src", "src"), opened)
    }

    @Test
    fun aForkWithoutATurnOfItsOwnHasNoDividerAndAnUnlistedSourceIsWordsOnly() {
        val lineage = forkLineageOf(forkOf("t2"), forkedTranscript.projection, emptyList(), ZoneOffset.UTC)
        transcript(lineage) {}
        rule.onNodeWithTag(FORK_ORIGIN_TAG).assertExists()
        rule.onNodeWithText("release-notes").assertExists()
        rule.onAllNodesWithTag(FORK_ORIGIN_LINK_TAG).assertCountEquals(0)
        rule.onAllNodesWithTag(FORK_DIVIDER_TAG).assertCountEquals(0)
    }

    @Test
    fun aSessionThatIsNoForkHasNoLineage() {
        assertNull(forkLineageOf(source, forkedTranscript.projection, listOf(source)))
    }

    private fun transcript(lineage: ForkLineage?, onOpen: (String) -> Unit) {
        rule.setContent {
            ChatHost(TetherSkin.Studio) {
                CompositionLocalProvider(LocalForkLineage provides lineage) {
                    ChatTranscript(
                        projection = forkedTranscript.projection,
                        tree = forkedTranscript.tree,
                        showThinking = false,
                        onFetchTurns = { _, _ -> },
                        zone = ZoneOffset.UTC,
                        listState = LazyListState(),
                        showTimeline = false,
                        onOpenSession = onOpen,
                    )
                }
            }
        }
        rule.waitForIdle()
    }
}

private val exactFork = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

/** The plates (design/w110/fork-390-* and forked-390-*): the Fork key and its confirmation sheet; the forked session's band + divider. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class MessageForkPhoneScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test
    fun forkKeyAndConfirmSheet() {
        rule.setContent {
            ChatHost(skin) {
                CompositionLocalProvider(LocalMessageActions provides actions()) {
                    ForkSheetOver {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            AgentBubble(agentBlock, timeLabel = "13:59", copyText = DRAFTS, turnId = "t1")
                            AgentBubble(TurnBlock(blockId = "msg-2", kind = "message", text = DONE, done = true), timeLabel = "14:01", copyText = DONE, turnId = "t2")
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(WellTag).captureRoboImage("src/test/screenshots/fork-confirm/${skin.id}-phone.png", roborazziOptions = exactFork)
    }

    @Test
    fun forkKey() {
        rule.setContent {
            ComposerHost(skin) {
                CompositionLocalProvider(LocalMessageActions provides actions()) {
                    OnChatWell { Column(Modifier.padding(16.dp)) { AgentBubble(agentBlock, timeLabel = "13:59", copyText = DRAFTS, turnId = "t1") } }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage("src/test/screenshots/fork-key/${skin.id}-phone.png", roborazziOptions = exactFork)
    }

    @Test
    fun forkedSession() {
        val lineage = forkLineageOf(forkOf("t1"), forkedTranscript.projection, listOf(source), ZoneOffset.UTC)
        rule.setContent {
            ChatHost(skin, wellHeight = 860.dp) {
                CompositionLocalProvider(LocalForkLineage provides lineage, LocalMessageActions provides actions(forkBlocks = mapOf("t1" to "t1:m0", "t2" to "t2:m0"))) {
                    ChatTranscript(
                        projection = forkedTranscript.projection,
                        tree = forkedTranscript.tree,
                        showThinking = false,
                        onFetchTurns = { _, _ -> },
                        zone = ZoneOffset.UTC,
                        listState = LazyListState(),
                        showTimeline = false,
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(WellTag).captureRoboImage("src/test/screenshots/forked-session/${skin.id}-phone.png", roborazziOptions = exactFork)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}

/** The confirmation as the phone shows it: the chat under the scrim, the sheet docked at the bottom (the Dialog's own content). */
@Composable
private fun ForkSheetOver(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        content()
        Box(Modifier.fillMaxSize().background(dialogScrim(LocalTetherTokens.current)), contentAlignment = Alignment.BottomCenter) {
            ForkConfirmSheetSurface(null, {}, {})
        }
    }
}
