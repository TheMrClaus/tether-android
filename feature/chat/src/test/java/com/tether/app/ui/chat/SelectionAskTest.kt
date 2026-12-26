package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.buildAnnotatedString
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.ChipKind
import com.tether.app.client.ReplyChip
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.model.ProviderCapabilities
import com.tether.app.protocol.model.ProviderInfo
import com.tether.app.protocol.reduce.ev
import com.tether.app.ui.text.MSG_TEXT_TAG
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val askSession = AgentSession(id = "s1", provider = "claude", name = "n", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1)
private val askProviders = listOf(ProviderInfo("claude", "Claude", "", true, ProviderCapabilities(fork = true)))
private const val CODE_REPLY = "Alpha bravo.\n\n```\nval secretValue = 42\n```"

/** An idle chat of one finished turn with no fork anchor (a chat from before the feature: its latest ended turn forks while idle). */
private fun idleChat() = ChatFixtures.fold(*ChatFixtures.turn("t1", "Say something.", CODE_REPLY, ChatFixtures.T_IDLE))

/** The same chat while a second turn runs: Ask only waits. */
private fun runningChat() = ChatFixtures.fold(
    *ChatFixtures.turn("t1", "Say something.", CODE_REPLY, ChatFixtures.T_IDLE),
    ev("turn_started", "t2", ts = ChatFixtures.T_IDLE + 60_000) { put("idempotencyKey", "k-t2") },
    ev("user_message_accepted", "t2", ts = ChatFixtures.T_IDLE + 60_000) { put("text", "More?") },
)

@OptIn(ExperimentalFoundationApi::class)
private class AskMenuSpy : TextContextMenuProvider {
    @Volatile var shown: TextContextMenuDataProvider? = null

    override suspend fun showTextContextMenu(dataProvider: TextContextMenuDataProvider) {
        shown = dataProvider
        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            if (shown === dataProvider) shown = null
        }
    }
}

/** L4b R8: the "Ask in side chat" chip under a text selection (selection-menu.tsx, globals.css:11627-11640). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
class SelectionAskTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val spy = AskMenuSpy()
    private val asked = mutableListOf<ReplyChip>()

    private fun show(chat: ChatFixtures.Folded, ask: SelectionAsk? = SelectionAsk(null) { asked += it }, viaVm: com.tether.app.ui.TetherViewModel? = null) {
        rule.setContent {
            CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides spy) {
                ChatHost(TetherSkin.StudioDark) {
                    val actions = if (viaVm != null) {
                        forkChatFor(viaVm, askSession, chat.projection, askProviders, listOf(askSession), 190, null).actions
                    } else {
                        MessageActions(onReply = { _, _, _ -> }, replyingTo = null, forkBlocks = emptyMap(), onFork = {}).withAsk(ask)
                    }
                    CompositionLocalProvider(LocalMessageActions provides actions) {
                        ChatTranscript(
                            projection = chat.projection, tree = chat.tree, showThinking = true, onFetchTurns = { _, _ -> },
                            zone = ChatFixtures.zone, listState = LazyListState(), showTimeline = false,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    /** Long-press the node showing [text]: the system callout opens (the spy) and 350 ms pass. */
    private fun select(text: String) {
        rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performTouchInput { longClick(centerLeft + Offset(24f, 0f)) }
        rule.waitUntil(20_000) { spy.shown != null }
        rule.mainClock.advanceTimeBy(350)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(250) // the chip's own 300 ms, its fade, and the frame that draws it
        rule.waitForIdle()
    }

    /** [select] for the tests that expect the chip: on a loaded host the chip's 300 ms and its frame can land after the fixed advance. */
    private fun selectAndWaitForChip(text: String) {
        select(text)
        rule.waitUntil(10_000) { chips().fetchSemanticsNodes().isNotEmpty() }
    }

    private fun chips() = rule.onAllNodesWithTag("selection-ask-chip", useUnmergedTree = true)

    /** tth-4gb4: the toolbar's own "Ask in side chat" item, as the callout's data has it now; null = not offered. */
    private fun askItem(): TextContextMenuItem? =
        spy.shown?.data()?.components?.filterIsInstance<TextContextMenuItem>()?.firstOrNull { it.label == ASK_IN_SIDE_CHAT }

    private fun selectAndWaitForAsk(text: String) {
        select(text)
        rule.waitUntil(10_000) { askItem() != null }
    }

    private fun pressAsk() {
        val item = askItem()!!
        rule.runOnUiThread { item.onClick(object : TextContextMenuSession { override fun close() {} }) }
        rule.waitForIdle()
    }

    @Test fun agentSelectionOffersTheToolbarItemAndPressAsksWithIds() {
        show(idleChat())
        selectAndWaitForAsk("Alpha bravo")
        chips().assertCountEquals(0) // tth-4gb4: nothing floats over a ready Ask
        pressAsk()
        assertEquals(1, asked.size)
        val chip = asked.single()
        assertEquals(ChipKind.Selection, chip.kind)
        assertEquals("t1", chip.turnId)
        assertEquals("t1:m0", chip.blockId)
        assertTrue("the asked words are a word of the message: ${chip.text}", chip.text in listOf("Alpha", "bravo", "bravo."))
        // the press clears the selection: the callout ends.
        rule.waitUntil(10_000) { spy.shown == null }
    }

    @Test fun theItemPressReachesTheSideChatModelOfTheSessionOnScreen() {
        val vm = com.tether.app.ui.TetherViewModel(ChatTestClient())
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        show(idleChat(), viaVm = vm)
        selectAndWaitForAsk("Alpha bravo")
        pressAsk()
        val ui = vm.sideChat.state.value
        assertNotNull("the press opened a side chat", ui)
        assertEquals("s1", ui!!.sourceId)
        assertEquals("t1:m0", ui.seed.chip.blockId)
        assertEquals(ChipKind.Selection, ui.seed.chip.kind)
    }

    @Test fun userMessageSelectionCarriesNoIds() {
        show(idleChat())
        selectAndWaitForAsk("Say something")
        pressAsk()
        assertEquals("", asked.single().turnId)
        assertEquals("", asked.single().blockId)
    }

    /** The waiting chip, the one that still floats (tth-4gb4). */
    private fun showWaiting() = show(runningChat(), ask = SelectionAsk(FORK_WAIT_TEXT) { asked += it })

    private fun assertChipTwentyEightDpUnderText() {
        showWaiting()
        selectAndWaitForChip("Alpha bravo")
        val text = rule.onNodeWithText("Alpha bravo", substring = true, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val chip = rule.onNodeWithTag("selection-ask-chip", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val dp = rule.activity.resources.displayMetrics.density
        val gap = (chip.top - text.bottom) / dp
        assertTrue("chip top is ${gap}dp under the text at density $dp, expected 28 (selection-menu.tsx:148)", gap in 26f..30f)
    }

    @Test fun theChipSitsTwentyEightDpUnderTheSelectedTextNotUnderTheHandles() = assertChipTwentyEightDpUnderText()

    /** ta-rk9b: Compose's handle extent is a fixed 100 px, so the 28 dp holds at a low and a high density too. */
    @Test @Config(qualifiers = "w412dp-h915dp-mdpi", shadows = [NoMagnifier::class])
    fun theChipOffsetHoldsAtOneDensity() = assertChipTwentyEightDpUnderText()

    @Test @Config(qualifiers = "w412dp-h915dp-560dpi", shadows = [NoMagnifier::class])
    fun theChipOffsetHoldsAtThreeAndAHalfDensity() = assertChipTwentyEightDpUnderText()

    @Test fun chipWaitsThreeHundredMilliseconds() {
        showWaiting()
        rule.onNodeWithText("Alpha bravo", substring = true, useUnmergedTree = true).performTouchInput { longClick(centerLeft + Offset(24f, 0f)) }
        rule.waitUntil(20_000) { spy.shown != null }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(100)
        chips().assertCountEquals(0)
        rule.mainClock.advanceTimeBy(300)
        chips().assertCountEquals(1)
    }

    @Test fun codeBlockSelectionOffersNothing() {
        show(idleChat())
        select("val secretValue")
        chips().assertCountEquals(0)
        assertNull("no toolbar item for a code block", askItem())
    }

    @Test fun aWaitingCodeBlockSelectionShowsNoChip() {
        showWaiting()
        select("val secretValue")
        chips().assertCountEquals(0)
    }

    @Test fun notOfferedMeansNoChip() {
        show(idleChat(), ask = null)
        rule.onNodeWithText("Alpha bravo", substring = true, useUnmergedTree = true).performTouchInput { longClick(centerLeft + Offset(24f, 0f)) }
        rule.waitUntil(20_000) { spy.shown != null }
        rule.mainClock.advanceTimeBy(500)
        chips().assertCountEquals(0)
        assertNull(askItem())
    }

    @Test fun waitingChipIsDisabledWithTheWaitText() {
        show(runningChat(), ask = SelectionAsk(FORK_WAIT_TEXT) { asked += it })
        selectAndWaitForChip("Alpha bravo")
        rule.onNodeWithTag("selection-ask-chip", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertTrue("a waiting chip presses nothing", asked.isEmpty())
        assertNull("the toolbar cannot show it disabled, so it has no item", askItem())
        rule.onNodeWithContentDescription("Ask in side chat: $FORK_WAIT_TEXT", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("selection-ask-chip", useUnmergedTree = true).assertIsNotEnabled()
    }

    // ---- the pure rules ----

    /** ta-dhvk: the chip's top at one density; [textTop] px down a box that starts [boxTop] px under a [bar] px status bar. */
    private fun chipTop(density: Float, textTop: Float, textHeight: Float = 60f, boxTop: Float = 0f, bar: Int = 0, boxHeight: Int = 2000): Int? {
        val d = Density(density)
        return with(d) {
            askChipTop(
                top = textTop, bottom = textTop + textHeight + SELECTION_HANDLE_EXTENT_PX, boxTopInWindow = boxTop, statusBar = bar,
                chipHeight = 44.dp.roundToPx(), boxHeight = boxHeight, gap = 28.dp.roundToPx(), clear = 56.dp.roundToPx(),
                toolbar = selectionToolbarHeight(),
            )
        }
    }

    @Test fun theToolbarHeightIsAospsInWholePixels() {
        assertEquals(128, Density(2f).selectionToolbarHeight())
        assertEquals(168, Density(2.625f).selectionToolbarHeight())
        assertEquals(224, Density(3.5f).selectionToolbarHeight())
    }

    @Test fun withNoRoomAboveTheChipGoesUnderTheToolbar() {
        // text 0..60, content bottom 160, then the toolbar with its margins.
        assertEquals(160 + 128, chipTop(2f, 0f))
        assertEquals(160 + 168, chipTop(2.625f, 0f))
        assertEquals(160 + 224, chipTop(3.5f, 0f))
    }

    @Test fun oneMorePixelOfRoomKeepsTheUsualPlace() {
        for ((density, toolbar, gap) in listOf(Triple(2f, 128, 56), Triple(2.625f, 168, 74), Triple(3.5f, 224, 98))) {
            val at = toolbar.toFloat()
            assertEquals("room at $density", toolbar + 60 + gap, chipTop(density, at))
            assertEquals("a pixel short at $density", toolbar - 1 + 160 + toolbar, chipTop(density, at - 1f))
        }
    }

    @Test fun theRoomAboveIsCountedInTheWindowUnderTheStatusBar() {
        // box 200px down the window, status bar 128px: 72px above text at 0, 168 above text at 96.
        assertEquals(160 + 168, chipTop(2.625f, 0f, boxTop = 200f, bar = 128))
        assertEquals(96 + 60 + 74, chipTop(2.625f, 96f, boxTop = 200f, bar = 128))
        // the same box with no status bar has the room.
        assertEquals(60 + 74, chipTop(2.625f, 0f, boxTop = 200f))
    }

    @Test fun underTheToolbarThatDoesNotFitKeepsTheUsualPlace() {
        // 2.625: chip 116px; under the toolbar needs 160 + 168 + 116 = 444.
        assertEquals(328, chipTop(2.625f, 0f, boxHeight = 444))
        assertEquals(60 + 74, chipTop(2.625f, 0f, boxHeight = 443))
        assertEquals(0 - 147 - 116, chipTop(2.625f, 0f, boxHeight = 200))
    }

    @Test fun atTheBottomItStillFlipsAbove() {
        assertEquals(1900 - 147 - 116, chipTop(2.625f, 1900f))
    }

    @Test fun noChipWithoutSelectedTextInTheBox() {
        assertNull("text ends at the top edge", chipTop(2.625f, -60f))
        assertNotNull("one pixel of text left", chipTop(2.625f, -59f))
        assertNull("text starts at the bottom edge", chipTop(2.625f, 2000f))
        assertNotNull(chipTop(2.625f, 1999f))
    }

    private fun piece(text: String, tagged: Boolean): AnnotatedString =
        buildAnnotatedString { append(text); if (tagged) addStringAnnotation(MSG_TEXT_TAG, "", 0, text.length) }

    @Test fun onlyMessageTextIsEligible() {
        assertEquals("hello world", selectionAskText(listOf(piece(" hello", true), piece("world ", true)))?.replace("\n", " "))
        assertNull("a code block piece", selectionAskText(listOf(piece("val x = 1", false))))
        assertNull("the head or the stub next to the words", selectionAskText(listOf(piece("You", false), piece("hello", true))))
        assertNull("blank", selectionAskText(listOf(piece("  ", true))))
        assertNotNull(selectionAskText(listOf(piece("hello", true), piece(" ", false))))
    }

    @Test fun offeredRules() {
        val pre = idleChat().projection
        val running = runningChat().projection
        val noop: (ReplyChip) -> Unit = {}
        // idle pre-feature chat: forkable at protocol 183, never below, never in the side variant, never without a native fork.
        assertNull("waits not", askOffer(askSession, pre, askProviders, 183, false, noop)?.waitText)
        assertNotNull(askOffer(askSession, pre, askProviders, 183, false, noop))
        assertNull("protocol 182", askOffer(askSession, pre, askProviders, 182, false, noop))
        assertNull("protocol unknown", askOffer(askSession, pre, askProviders, null, false, noop))
        assertNull("side variant", askOffer(askSession, pre, askProviders, 190, true, noop))
        assertNull("provider cannot fork", askOffer(askSession, pre, listOf(ProviderInfo("claude", "Claude", "", true, ProviderCapabilities(fork = false))), 190, false, noop))
        // a running turn on a pre-feature chat: the chip waits.
        assertEquals(FORK_WAIT_TEXT, askOffer(askSession, running, askProviders, 190, false, noop)?.waitText)
        assertEquals("Available when this turn ends", FORK_WAIT_TEXT)
    }
}

/**
 * The real OS selection toolbar: NO spy provider, so the row gets what it gets in the app (the spy of [SelectionAskTest] stands in for
 * the platform's provider and hid a missing Copy). Robolectric's floating action mode is read from the decor view.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
class SelectionAskPlatformToolbarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val asked = mutableListOf<ReplyChip>()

    private fun show(ask: SelectionAsk? = SelectionAsk(null) { asked += it }, chat: ChatFixtures.Folded = idleChat()) {
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                val actions = MessageActions(onReply = { _, _, _ -> }, replyingTo = null, forkBlocks = emptyMap(), onFork = {}).withAsk(ask)
                CompositionLocalProvider(LocalMessageActions provides actions) {
                    ChatTranscript(
                        projection = chat.projection, tree = chat.tree, showThinking = true, onFetchTurns = { _, _ -> },
                        zone = ChatFixtures.zone, listState = LazyListState(), showTimeline = false,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun mode(): android.view.ActionMode? {
        val decor = rule.activity.window.decorView
        val f = decor.javaClass.getDeclaredField("mFloatingActionMode").apply { isAccessible = true }
        return f.get(decor) as android.view.ActionMode?
    }

    private fun menu(): List<android.view.MenuItem> {
        val m = mode()?.menu ?: return emptyList()
        return (0 until m.size()).map { m.getItem(it) }
    }

    private fun titles() = menu().map { it.title.toString() }

    private fun chips() = rule.onAllNodesWithTag("selection-ask-chip", useUnmergedTree = true)

    /** Long-press the node showing [text]: the platform toolbar opens; then the chip's 300 ms and its fade pass. */
    private fun select(text: String) {
        rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performTouchInput { longClick(centerLeft + Offset(24f, 0f)) }
        rule.waitUntil(20_000) { menu().isNotEmpty() }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
    }

    private fun selectAndWaitForChip(text: String) {
        select(text)
        rule.waitUntil(10_000) { chips().fetchSemanticsNodes().isNotEmpty() }
    }

    private fun pressCopy() {
        val item = menu().first { it.title.toString() == "Copy" }
        rule.runOnUiThread { mode()!!.menu.performIdentifierAction(item.itemId, 0) }
        rule.waitForIdle()
    }

    private fun clipboardText(): String {
        val cm = rule.activity.getSystemService(android.content.ClipboardManager::class.java)
        return cm.primaryClip!!.getItemAt(0).text.toString()
    }

    private fun selectAndWaitForAsk(text: String) {
        select(text)
        rule.waitUntil(10_000) { ASK_IN_SIDE_CHAT in titles() }
    }

    private fun assertToolbarAndChip() {
        show()
        selectAndWaitForAsk("Alpha bravo")
        assertEquals("Copy first: ${titles()}", "Copy", titles().first())
        assertTrue("Select all too: ${titles()}", "Select all" in titles())
        assertEquals("no item twice: ${titles()}", titles().distinct(), titles())
        chips().assertCountEquals(0) // tth-4gb4: the item, nothing floating
    }

    @Test fun aWordShowsTheOsToolbarWithCopyFirstAndAskInSideChat() = assertToolbarAndChip()

    @Test @Config(qualifiers = "w840dp-h1280dp-240dpi", shadows = [NoMagnifier::class])
    fun tabletWidthShowsBothToo() = assertToolbarAndChip()

    @Test fun copyPutsExactlyTheSelectedWordOnTheClipboard() {
        show()
        selectAndWaitForAsk("Alpha bravo")
        pressCopy()
        assertEquals("Alpha", clipboardText())
    }

    @Test fun aCodeFenceShowsCopyAndNoChip() {
        show()
        select("val secretValue")
        assertEquals("Copy", titles().first())
        assertTrue("no Ask item: ${titles()}", ASK_IN_SIDE_CHAT !in titles())
        chips().assertCountEquals(0)
        pressCopy()
        assertTrue("the clipboard holds a piece of the code: ${clipboardText()}", clipboardText().isNotBlank() && clipboardText() in "val secretValue = 42")
    }

    @Test fun aPressOnTheItemAsksAndEndsTheSelectionAndTheToolbar() {
        show()
        selectAndWaitForAsk("Alpha bravo")
        val item = menu().first { it.title.toString() == ASK_IN_SIDE_CHAT }
        rule.runOnUiThread { mode()!!.menu.performIdentifierAction(item.itemId, 0) }
        rule.waitForIdle()
        assertEquals("Alpha", asked.single().text)
        chips().assertCountEquals(0)
        rule.waitUntil(10_000) { mode() == null }
    }

    @Test fun aRunningTurnStillShowsCopyNextToTheWaitingChip() {
        show(SelectionAsk(FORK_WAIT_TEXT) { asked += it }, runningChat())
        selectAndWaitForChip("Alpha bravo")
        assertEquals("Copy first: ${titles()}", "Copy", titles().first())
        assertTrue("a waiting Ask is the chip, not an item: ${titles()}", ASK_IN_SIDE_CHAT !in titles())
    }

    /** The row draws a bidi control as ⟨U+202E⟩; Copy on the Ask row puts the source characters back (SafeCopyClipboard). */
    @Test fun copyOnAnAskRowPutsTheSourceCharactersNotTheDrawnTokens() {
        val source = "Fix the \u202Eparser\u202C bug now"
        show(chat = ChatFixtures.fold(*ChatFixtures.turn("t1", source, CODE_REPLY, ChatFixtures.T_IDLE)))
        select("Fix the")
        val all = menu().first { it.title.toString() == "Select all" }
        rule.runOnUiThread { mode()!!.menu.performIdentifierAction(all.itemId, 0) }
        rule.mainClock.advanceTimeBy(600)
        rule.waitUntil(20_000) { "Copy" in titles() }
        pressCopy()
        // "Select all" takes the row's head too, so the message's line is looked for inside the copied text.
        assertTrue("the source characters, not the drawn tokens: ${clipboardText()}", source in clipboardText() && "U+202" !in clipboardText())
    }

    @Test fun notOfferedShowsCopyAndNoChip() {
        show(ask = null)
        select("Alpha bravo")
        assertEquals("Copy", titles().first())
        assertTrue(ASK_IN_SIDE_CHAT !in titles())
        chips().assertCountEquals(0)
    }
}

private val exactAsk = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

/** L4b R8 goldens: the waiting chip under the selected agent text, phone width, one per skin (tth-4gb4: a ready Ask floats nothing). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
class SelectionAskScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val spy = AskMenuSpy()

    private fun capture(chat: ChatFixtures.Folded, ask: SelectionAsk, name: String) {
        rule.setContent {
            CompositionLocalProvider(LocalTextContextMenuToolbarProvider provides spy) {
                ChatHost(skin) {
                    val actions = MessageActions(onReply = { _, _, _ -> }, replyingTo = null, forkBlocks = emptyMap(), onFork = {}).withAsk(ask)
                    CompositionLocalProvider(LocalMessageActions provides actions) {
                        ChatTranscript(
                            projection = chat.projection, tree = chat.tree, showThinking = true, onFetchTurns = { _, _ -> },
                            zone = ChatFixtures.zone, listState = LazyListState(), showTimeline = false,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Alpha bravo", substring = true, useUnmergedTree = true).performTouchInput { longClick(centerLeft + Offset(24f, 0f)) }
        rule.waitUntil(20_000) { spy.shown != null }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(250)
        rule.waitForIdle()
        rule.onNodeWithTag(WellTag).captureRoboImage("src/test/screenshots/$name/${skin.id}-phone.png", roborazziOptions = exactAsk)
    }

    @Test fun waiting() = capture(runningChat(), SelectionAsk(FORK_WAIT_TEXT) {}, "selection-ask-wait")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
