package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ChipKind
import com.tether.app.client.ReplyChip
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.MessageContextExcerpt
import com.tether.app.protocol.model.TurnBlock
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import java.time.ZoneOffset
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val SIDE_ID = ComposerFixtures.SESSION_ID
private const val FORK_AT_MS = 1_765_115_940_000L // 2025-12-07 13:59 UTC
private const val T0 = 1_765_115_880_000L
private const val DRAFTS_TEXT = "Here are three drafts:\n\n- Reply to any agent message: the composer shows what you are answering.\n" +
    "- Fork a session from any finished turn; the original stays as it is."

private val sideEnv = SideChatEnv("release-notes", SIDE_ID, 1L, "t1", FORK_AT_MS)

/** The side chat's transcript: the copied turn t1 (up to the fork), then, when [own], its own turn t2. */
private fun sideTranscript(own: Boolean): ChatFixtures.Folded = ChatFixtures.fold(
    *ChatFixtures.turn("t1", "Draft three release-note bullets for the message actions work.", DRAFTS_TEXT, T0),
    *(if (own) ChatFixtures.turn("t2", "What does Fork mean here?", "It copies the conversation up to that turn.", T0 + 480_000) else emptyArray()),
)

private fun consentFor(id: String) = ConsentActions(
    sessionId = id, origin = null, lock = null, decided = emptySet(), questionUnavailable = null,
    onApproval = { _, _, _, _, _ -> com.tether.app.client.ConsentResult.NotConnected },
    onAnswer = { _, _, _, _ -> com.tether.app.client.ConsentResult.NotConnected },
    onOpenRun = {},
)

@Composable
private fun SideTranscript(folded: ChatFixtures.Folded, store: TranscriptScrollStore, env: SideChatEnv? = sideEnv, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalSideChat provides env, LocalTranscriptScrollStore provides store) {
        ChatTranscript(
            projection = folded.projection,
            tree = folded.tree,
            showThinking = false,
            onFetchTurns = { _, _ -> },
            // The app's own canvas here is the panel (ChatScreen: globals.css:11715), not the transcript's default well.
            modifier = if (env != null) modifier.background(LocalTetherTokens.current.css.bgPanel) else modifier,
            wellBackground = env == null,
            zone = ZoneOffset.UTC,
            listState = store.scrollFor(SIDE_ID).listState,
            showTimeline = false,
            consent = consentFor(SIDE_ID),
        )
    }
}

@Composable
private fun SideComposer(folded: ChatFixtures.Folded, reply: ComposerReply?, env: SideChatEnv? = sideEnv) {
    CompositionLocalProvider(LocalSideChat provides env) {
        Composer(
            session = ComposerFixtures.session,
            projection = folded.projection,
            controls = SessionControlFixtures.claudeIdleControls,
            serverNow = { ComposerFixtures.BUSY_NOW },
            onSend = { _, _ -> true },
            onInterrupt = { com.tether.app.client.InterruptResult.Sent },
            onQueueEdit = { _, _ -> },
            onQueueRemove = {},
            onRequestControls = {},
            liveness = ComposerLiveness.Live,
            tree = folded.tree,
            controlActions = SessionControlFixtures.Recorder().actions(),
            reply = reply,
        )
    }
}

/** The open sheet as the web frames capture 62: the transcript over the composer, the chip seeded. */
@Composable
private fun OpenSideChat(folded: ChatFixtures.Folded, store: TranscriptScrollStore, chip: ReplyChip?) {
    CompositionLocalProvider(LocalTranscriptScrollStore provides store) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { SideTranscript(folded, store, modifier = Modifier.fillMaxSize()) }
            SideComposer(folded, chip?.let { ComposerReply(it.excerpt) {} })
        }
    }
}

private fun selectionChip(ids: Boolean = true) = ReplyChip(if (ids) "t1" else "", if (ids) "t1:m0" else "", "Explain the build", ChipKind.Selection, "src")

/** L4b R9-R13: the side chat's sheet, its own chat's variant, the context chip and stub. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SideChatBehaviourTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun sheet(body: SideChatBody, onRetry: () -> Unit = {}, onKeep: () -> Unit = {}, onClose: () -> Unit = {}, content: @Composable () -> Unit = {}) {
        rule.setContent {
            ChatHost(TetherSkin.Studio, wellHeight = 700.dp) {
                SideChatSheet("release-notes", body, onRetry, onKeep, onClose, Modifier.fillMaxSize(), content)
            }
        }
        rule.waitForIdle()
    }

    // ---- R9 ----------------------------------------------------------------------------------------------------------------

    @Test fun startingShowsItsWordsAndKeepWaitsForTheSideChat() {
        var kept = 0
        sheet(SideChatBody.Starting, onKeep = { kept++ })
        rule.onNodeWithText(SIDE_CHAT_STARTING).assertIsDisplayed()
        rule.onNodeWithText("from release-notes").assertIsDisplayed()
        rule.onNodeWithText(SIDE_CHAT_NOTE).assertIsDisplayed()
        rule.onNodeWithTag(SIDE_CHAT_KEEP_TAG).assertIsNotEnabled()
        rule.onNodeWithTag(SIDE_CHAT_KEEP_TAG).performClick()
        assertEquals(0, kept)
    }

    @Test fun anErrorShowsItsTextAndTryAgainRetries() {
        var retried = 0
        sheet(SideChatBody.Error("Could not start the side chat: this engine cannot fork a conversation."), onRetry = { retried++ })
        rule.onNodeWithText("Could not start the side chat: this engine cannot fork a conversation.").assertIsDisplayed()
        rule.onNodeWithTag(SIDE_CHAT_RETRY_TAG).performClick()
        assertEquals(1, retried)
        rule.onNodeWithTag(SIDE_CHAT_KEEP_TAG).assertIsNotEnabled()
    }

    @Test fun anOpenSheetKeepsAndClosesAndNamesItsCloseKey() {
        var kept = 0
        var closed = 0
        sheet(SideChatBody.Open, onKeep = { kept++ }, onClose = { closed++ }) { Box(Modifier.testTag("body")) }
        rule.onNodeWithTag(SIDE_CHAT_KEEP_TAG).assertIsEnabled().performClick()
        rule.onNodeWithContentDescription(SIDE_CHAT_CLOSE_DESCRIPTION).performClick()
        assertEquals(1, kept)
        assertEquals(1, closed)
        rule.onNodeWithTag("body").assertExists()
    }

    @Test fun draggingTheHandleDownSixtyDpCloses() {
        var closed = 0
        sheet(SideChatBody.Open, onClose = { closed++ })
        rule.onNodeWithTag(SIDE_CHAT_HANDLE_TAG).performTouchInput { down(center); moveBy(Offset(0f, 60.dp.toPx())); up() }
        rule.waitForIdle()
        assertEquals(1, closed)
    }

    @Test fun aCancelledDragPastFortyEightDpClosesLikeThePointerCancelOfTheWeb() {
        var closed = 0
        sheet(SideChatBody.Open, onClose = { closed++ })
        rule.onNodeWithTag(SIDE_CHAT_HANDLE_TAG).performTouchInput { down(center); moveBy(Offset(0f, 60.dp.toPx())); cancel() }
        rule.waitForIdle()
        assertEquals(1, closed)
    }

    @Test fun aCancelledShortDragSpringsBack() {
        var closed = 0
        sheet(SideChatBody.Open, onClose = { closed++ })
        rule.onNodeWithTag(SIDE_CHAT_HANDLE_TAG).performTouchInput { down(center); moveBy(Offset(0f, 30.dp.toPx())); cancel() }
        rule.waitForIdle()
        assertEquals(0, closed)
    }

    // ---- F1: Keep announces and Keep/Close focus the main composer (dashboard.tsx:1078-1094, :2883) -------------------------

    @Test fun keepSaysKeptAsASessionInAPoliteLiveRegionThatExistedBeforeTheFirstKeep() {
        val kept = androidx.compose.runtime.mutableIntStateOf(0)
        rule.setContent { ChatHost(TetherSkin.Studio, wellHeight = 200.dp) { Box(Modifier.fillMaxSize()) { MainSideChatSignals(0, kept.intValue) {} } } }
        rule.waitForIdle()
        // ta-rk9b: the region exists up front and says nothing, so the FIRST Keep changes the text of a node already in the tree.
        val before = rule.onNodeWithTag(SIDE_CHAT_ANNOUNCE_TAG).fetchSemanticsNode().config
        assertEquals(listOf(""), before[SemanticsProperties.ContentDescription])
        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Polite, before.getOrNull(SemanticsProperties.LiveRegion))
        kept.intValue = 1
        rule.waitForIdle()
        val config = rule.onNodeWithTag(SIDE_CHAT_ANNOUNCE_TAG).fetchSemanticsNode().config
        assertEquals(listOf("Kept as a session"), config[SemanticsProperties.ContentDescription].map { it.removeSuffix("\u200b") })
        assertEquals(androidx.compose.ui.semantics.LiveRegionMode.Polite, config.getOrNull(SemanticsProperties.LiveRegion))
    }

    @Test fun theMainComposerTakesFocusWhenTheKeepOrCloseCounterMoves() {
        val seq = androidx.compose.runtime.mutableIntStateOf(0)
        rule.setContent {
            ComposerHost(TetherSkin.Studio) { CompositionLocalProvider(LocalMainComposerFocusSeq provides seq.intValue) { SideComposer(sideTranscript(true), null, env = null) } }
        }
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).assertIsNotFocused()
        seq.intValue = 1
        rule.waitForIdle()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).assertIsFocused()
    }

    @Test fun draggingTheHandleThirtyDpSpringsBack() {
        var closed = 0
        sheet(SideChatBody.Open, onClose = { closed++ })
        rule.onNodeWithTag(SIDE_CHAT_HANDLE_TAG).performTouchInput { down(center); moveBy(Offset(0f, 30.dp.toPx())); up() }
        rule.waitForIdle()
        assertEquals(0, closed)
        rule.onNodeWithTag(SIDE_CHAT_SHEET_TAG).assertIsDisplayed()
    }

    // ---- Q2: Android Back -------------------------------------------------------------------------------------------------

    @Test fun backWithTheSheetUpIsConsumedAndNeverCloses() {
        var closed = 0
        var kept = 0
        sheet(SideChatBody.Open, onKeep = { kept++ }, onClose = { closed++ })
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals("Back must not send side-chat-close", 0, closed)
        assertEquals(0, kept)
        rule.onNodeWithTag(SIDE_CHAT_SHEET_TAG).assertIsDisplayed()
    }

    @Test fun backDismissesTheInnerLayerFirstAndThenTheSheetStays() {
        var closed = 0
        var inner = 0
        sheet(SideChatBody.Open, onClose = { closed++ }) { BackHandler(enabled = true) { inner++ } }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(1, inner)
        assertEquals(0, closed)
        rule.onNodeWithTag(SIDE_CHAT_SHEET_TAG).assertIsDisplayed()
    }

    // ---- R10 / BLOCKING #1 -----------------------------------------------------------------------------------------------

    @Test fun theSideComposerHasNoAttachKeyAndTheOrdinaryOneHasIt() {
        val h = ControlsHost(rule)
        h.sideChat = sideEnv
        h.show()
        rule.onAllNodesWithContentDescription("Add attachment").assertCountEquals(0)
    }

    @Test fun theOrdinaryComposerKeepsItsAttachKey() {
        val h = ControlsHost(rule)
        h.show()
        rule.onAllNodesWithContentDescription("Add attachment").assertCountEquals(1)
    }

    @Test fun theSideComposerShowsNoPromptSuggestion() {
        val h = ControlsHost(rule)
        h.sideChat = sideEnv
        h.session = ComposerFixtures.session.copy(promptSuggestion = kotlinx.serialization.json.JsonPrimitive("Run the tests again"))
        h.show()
        rule.onAllNodesWithTag(PROMPT_SUGGESTION_CHIP_TAG).assertCountEquals(0)
        rule.onAllNodesWithText("Run the tests again").assertCountEquals(0)
    }

    @Test fun theSideComposerAsksAboutTheSelectionThenMessagesTheSideChat() {
        val own = mutableStateOfFolded(false)
        rule.setContent { ChatHost(TetherSkin.Studio, wellHeight = 700.dp) { SideComposer(own.value, null) } }
        rule.onNodeWithText("Ask about the selection…").assertExists()
        rule.onAllNodesWithText("Message the side chat…").assertCountEquals(0)
        own.value = sideTranscript(true)
        rule.waitForIdle()
        rule.onNodeWithText("Message the side chat…").assertExists()
        rule.onAllNodesWithText("Ask about the selection…").assertCountEquals(0)
    }

    @Test fun thePrefixLineNamesTheTimeAndTurnsAndTheCopiedTurnShowsWhenOpened() {
        val store = TranscriptScrollStore()
        val folded = sideTranscript(true)
        rule.setContent { ChatHost(TetherSkin.Studio, wellHeight = 700.dp) { SideTranscript(folded, store, modifier = Modifier.fillMaxSize()) } }
        rule.waitForIdle()
        rule.onNodeWithText("Conversation up to 13:59 · 1 turn").assertIsDisplayed()
        rule.onAllNodesWithText("Draft three release-note bullets for the message actions work.").assertCountEquals(0)
        rule.onNodeWithText("What does Fork mean here?").assertIsDisplayed()
        rule.onNodeWithTag(SIDE_CHAT_PREFIX_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Draft three release-note bullets for the message actions work.").assertExists()
        assertEquals(listOf("Expanded"), rule.onNodeWithTag(SIDE_CHAT_PREFIX_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)?.let { listOf(it) })
    }

    @Test fun aSideChatWithNoTurnOfItsOwnShowsTheEmptyState() {
        val store = TranscriptScrollStore()
        val folded = sideTranscript(false)
        rule.setContent { ChatHost(TetherSkin.Studio, wellHeight = 700.dp) { SideTranscript(folded, store, modifier = Modifier.fillMaxSize()) } }
        rule.waitForIdle()
        rule.onNodeWithText(SIDE_CHAT_EMPTY_TITLE).assertIsDisplayed()
        rule.onNodeWithText(SIDE_CHAT_EMPTY_HINT).assertIsDisplayed()
    }

    @Test fun anOwnTurnEndsTheEmptyState() {
        val store = TranscriptScrollStore()
        val folded = sideTranscript(true)
        rule.setContent { ChatHost(TetherSkin.Studio, wellHeight = 700.dp) { SideTranscript(folded, store, modifier = Modifier.fillMaxSize()) } }
        rule.waitForIdle()
        rule.onAllNodesWithText(SIDE_CHAT_EMPTY_TITLE).assertCountEquals(0)
    }

    @Test fun theSideVariantDrawsNoOriginBandAndTheOrdinaryForkDoes() {
        val fork = AgentSession(
            id = "side-1", provider = "claude", name = "side", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1,
            forkedFrom = buildJsonObject { put("sessionId", "src"); put("name", "release-notes"); put("throughTurnId", "t1"); put("at", FORK_AT_MS) },
        )
        val folded = sideTranscript(true)
        assertEquals(null, forkLineageFor(true, fork, folded.projection, emptyList()))
        assertNotNull(forkLineageFor(false, fork, folded.projection, emptyList()))
    }

    // ---- R11 -------------------------------------------------------------------------------------------------------------

    private fun chipComposer(chip: ReplyChip?, store: TranscriptScrollStore, onClear: () -> Unit = {}) {
        chip?.let { store.scrollFor(SIDE_ID).contextChip = it }
        rule.setContent {
            CompositionLocalProvider(LocalTranscriptScrollStore provides store) {
                ChatHost(TetherSkin.Studio, wellHeight = 700.dp) { SideComposer(sideTranscript(true), chip?.let { ComposerReply(it.excerpt, onClear) }) }
            }
        }
        rule.waitForIdle()
    }

    @Test fun aSelectionChipSaysAskingAboutWithTheTextQuoteGlyphAndRemovesAsASelection() {
        var cleared = 0
        chipComposer(selectionChip(), TranscriptScrollStore()) { cleared++ }
        rule.onNodeWithText(ASKING_ABOUT).assertExists()
        rule.onAllNodesWithText(REPLYING_TO).assertCountEquals(0)
        rule.onNodeWithTag(COMPOSER_CONTEXT_ICON_SELECTION_TAG).assertExists()
        rule.onNodeWithContentDescription(COMPOSER_SELECTION_REMOVE_DESCRIPTION).performClick()
        assertEquals(1, cleared)
    }

    @Test fun aReplyChipKeepsItsWordsGlyphAndRemoveLabel() {
        chipComposer(ReplyChip("t1", "t1:m0", "Explain the build"), TranscriptScrollStore())
        rule.onNodeWithText(REPLYING_TO).assertExists()
        rule.onAllNodesWithText(ASKING_ABOUT).assertCountEquals(0)
        rule.onNodeWithTag(COMPOSER_CONTEXT_ICON_REPLY_TAG).assertExists()
        rule.onNodeWithContentDescription(COMPOSER_REPLY_REMOVE_DESCRIPTION).assertExists()
    }

    private fun jumpRig(chip: ReplyChip): TranscriptScrollStore {
        val store = TranscriptScrollStore()
        store.scrollFor(SIDE_ID).contextChip = chip
        val many = ChatFixtures.fold(*(1..14).flatMap { i -> ChatFixtures.turn("t$i", "Question number $i", "Answer number $i", T0 + i * 60_000L).toList() }.toTypedArray())
        rule.setContent {
            CompositionLocalProvider(LocalTranscriptScrollStore provides store) {
                ChatHost(TetherSkin.Studio, wellHeight = 900.dp) {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.height(220.dp)) { SideTranscript(many, store, env = null, modifier = Modifier.fillMaxSize()) }
                        SideComposer(many, ComposerReply(chip.excerpt) {}, env = null)
                    }
                }
            }
        }
        rule.waitForIdle()
        return store
    }

    @Test fun pressingTheChipJumpsToTheMessageItIsAbout() {
        jumpRig(ReplyChip("t3", "t3:m0", "Selected words", ChipKind.Selection, "src"))
        rule.onNodeWithText("Answer number 3").assertIsNotDisplayed()
        rule.onNodeWithTag(COMPOSER_REPLY_JUMP_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Answer number 3").assertIsDisplayed()
    }

    @Test fun aSelectionChipWithNoIdsJumpsNowhere() {
        val store = jumpRig(ReplyChip("", "", "Selected words", ChipKind.Selection, "src"))
        val before = store.scrollFor(SIDE_ID).listState.firstVisibleItemIndex
        rule.onNodeWithTag(COMPOSER_REPLY_JUMP_TAG).performClick()
        rule.waitForIdle()
        assertEquals(before, store.scrollFor(SIDE_ID).listState.firstVisibleItemIndex)
    }

    // ---- R12 -------------------------------------------------------------------------------------------------------------

    private fun stubBlock(kind: String, ids: Boolean = true) = TurnBlock(
        blockId = "user:t2", kind = "user_message", text = "Why does it do that?",
        context = MessageContextExcerpt(kind, "Explain the build", if (ids) "t1" else null, if (ids) "t1:m0" else null),
    )

    @Test fun aSentSelectionStubSaysAskingAboutWithTheTextQuoteGlyphAndJumps() {
        val jumps = mutableListOf<Pair<String, String>>()
        rule.setContent {
            CompositionLocalProvider(LocalMessageJump provides { t, b -> jumps += t to b }) {
                ComposerHost(TetherSkin.Studio) { UserBubble(stubBlock("selection"), timeLabel = "14:01") }
            }
        }
        rule.onNodeWithText(ASKING_ABOUT).assertExists()
        rule.onNodeWithTag(COMPOSER_CONTEXT_ICON_SELECTION_TAG, useUnmergedTree = true).assertExists()
        assertEquals(listOf("Asking about: Explain the build. Show message"), rule.onNodeWithTag(REPLY_STUB_TAG).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription))
        rule.onNodeWithTag(REPLY_STUB_TAG).performClick()
        assertEquals(listOf("t1" to "t1:m0"), jumps)
    }

    @Test fun aSentReplyStubKeepsReplyingTo() {
        rule.setContent { ComposerHost(TetherSkin.Studio) { UserBubble(stubBlock("reply"), timeLabel = "14:01") } }
        rule.onNodeWithText(REPLYING_TO).assertExists()
        rule.onAllNodesWithText(ASKING_ABOUT).assertCountEquals(0)
        rule.onNodeWithTag(COMPOSER_CONTEXT_ICON_REPLY_TAG, useUnmergedTree = true).assertExists()
    }

    @Test fun theStubIsA44dpTouchBoxAndTheRowKeepsItsHeight() {
        rule.setContent { ComposerHost(TetherSkin.Studio) { Box(Modifier.padding(8.dp)) { UserBubble(stubBlock("selection"), timeLabel = "14:01") } } }
        rule.waitForIdle()
        val dp = rule.density.density
        val box = rule.onNodeWithTag(REPLY_STUB_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue("stub touch ${box.height / dp}dp >= 44", box.height / dp >= 44f - 0.5f)
    }

    // ---- R13 -------------------------------------------------------------------------------------------------------------

    @Test fun aKeptSideChatsBandSaysSideChatOf() {
        val source = AgentSession(id = "src", provider = "claude", name = "release-notes", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1)
        val kept = source.copy(
            id = "side-1", name = "side",
            forkedFrom = buildJsonObject { put("sessionId", "src"); put("name", "release-notes"); put("throughTurnId", "t1"); put("at", FORK_AT_MS) },
            sideChat = buildJsonObject { put("of", "src"); put("kept", true) },
        )
        val lineage = forkLineageOf(kept, sideTranscript(true).projection, listOf(source), ZoneOffset.UTC)
        assertEquals("Side chat of ", lineage?.origin?.lead)
        assertEquals("", lineage?.origin?.tail)
        assertEquals("Forked from ", forkLineageOf(kept.copy(sideChat = null), sideTranscript(true).projection, listOf(source), ZoneOffset.UTC)?.origin?.lead)
    }
}

private fun mutableStateOfFolded(own: Boolean) = androidx.compose.runtime.mutableStateOf(sideTranscript(own))

private val exactSide = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

/** L4b: the side chat's goldens at phone width, one per skin: starting, error, open, prefix opened, the composer chip, the sent stub, the kept band. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SideChatScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String, tag: String = WellTag) {
        rule.waitForIdle()
        rule.onNodeWithTag(tag).captureRoboImage("src/test/screenshots/$name/${skin.id}-phone.png", roborazziOptions = exactSide)
    }

    private fun sheet(body: SideChatBody, content: @Composable () -> Unit = {}) {
        rule.setContent { ChatHost(skin, wellHeight = 788.dp) { SideChatSheet("forker", body, {}, {}, {}, Modifier.fillMaxSize(), content) } }
    }

    private fun toTop(state: androidx.compose.foundation.lazy.LazyListState) {
        rule.runOnIdle { kotlinx.coroutines.runBlocking { state.scrollToItem(0) } }
        rule.waitForIdle()
    }

    @Test fun starting() { sheet(SideChatBody.Starting); shot("side-chat-starting") }

    @Test fun error() {
        sheet(SideChatBody.Error("Could not start the side chat: this engine cannot fork a conversation."))
        shot("side-chat-error")
    }

    @Test fun open() {
        val store = TranscriptScrollStore()
        val folded = sideTranscript(false)
        store.scrollFor(SIDE_ID).contextChip = selectionChip()
        sheet(SideChatBody.Open) { OpenSideChat(folded, store, selectionChip()) }
        shot("side-chat-open")
    }

    @Test fun prefixOpen() {
        val store = TranscriptScrollStore()
        val folded = sideTranscript(true)
        sheet(SideChatBody.Open) { OpenSideChat(folded, store, null) }
        rule.waitForIdle()
        rule.onNodeWithTag(SIDE_CHAT_PREFIX_TAG).performClick()
        rule.waitForIdle()
        toTop(store.scrollFor(SIDE_ID).listState) // the web's 62d starts at the prefix line
        shot("side-chat-prefix-open")
    }

    @Test fun askingChip() {
        val store = TranscriptScrollStore()
        store.scrollFor(SIDE_ID).contextChip = selectionChip()
        rule.setContent {
            CompositionLocalProvider(LocalTranscriptScrollStore provides store) {
                ComposerHost(skin) { SideComposer(sideTranscript(false), ComposerReply(selectionChip().excerpt) {}, env = null) }
            }
        }
        shot("composer-asking-chip", ComposerTag)
    }

    @Test fun sentStub() {
        rule.setContent {
            ChatHost(skin, wellHeight = 200.dp) {
                Box(Modifier.padding(16.dp)) {
                    UserBubble(
                        TurnBlock(
                            blockId = "user:t2", kind = "user_message", text = "Why does it do that?",
                            context = MessageContextExcerpt("selection", "Explain the build", "t1", "t1:m0"),
                        ),
                        timeLabel = "14:01",
                    )
                }
            }
        }
        shot("sent-stub-selection")
    }

    @Test fun keptBand() {
        val source = AgentSession(id = "src", provider = "claude", name = "release-notes", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1)
        val kept = source.copy(
            id = "side-1", name = "side",
            forkedFrom = buildJsonObject { put("sessionId", "src"); put("name", "release-notes"); put("throughTurnId", "t1"); put("at", FORK_AT_MS) },
            sideChat = buildJsonObject { put("of", "src"); put("kept", true) },
        )
        val folded = sideTranscript(true)
        val lineage = forkLineageOf(kept, folded.projection, listOf(source), ZoneOffset.UTC)
        val listState = androidx.compose.foundation.lazy.LazyListState()
        rule.setContent {
            ChatHost(skin, wellHeight = 520.dp) {
                CompositionLocalProvider(LocalForkLineage provides lineage) {
                    ChatTranscript(folded.projection, folded.tree, false, { _, _ -> }, Modifier.fillMaxSize(), zone = ZoneOffset.UTC, listState = listState, showTimeline = false)
                }
            }
        }
        toTop(listState) // the web's 62f starts at the origin band
        shot("side-chat-kept-band")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
