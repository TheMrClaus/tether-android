package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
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

/**
 * Owner 12-22: ONE pill, the real OS selection toolbar (no spy provider: the platform path Compose installs when nothing is provided).
 * Robolectric's floating action mode is read from the decor view; its menu is what the toolbar shows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
class SelectionAskTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val asked = mutableListOf<ReplyChip>()

    private fun show(chat: ChatFixtures.Folded, ask: SelectionAsk? = SelectionAsk(null) { asked += it }, viaVm: com.tether.app.ui.TetherViewModel? = null) {
        rule.setContent {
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
        rule.waitForIdle()
    }

    private fun mode(): android.view.ActionMode? {
        val decor = rule.activity.window.decorView
        val f = decor.javaClass.getDeclaredField("mFloatingActionMode").apply { isAccessible = true }
        return f.get(decor) as android.view.ActionMode?
    }

    private fun menu(): List<android.view.MenuItem> {
        val m = mode() ?: return emptyList()
        return m.menu.let { menu -> (0 until menu.size()).map { menu.getItem(it) } }
    }

    /** Long-press the node showing [text]: the platform toolbar opens with its items. */
    private fun select(text: String) {
        rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performTouchInput { longClick(centerLeft + Offset(24f, 0f)) }
        rule.waitUntil(20_000) { menu().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun titles() = menu().map { it.title.toString() }

    private fun press(title: String) {
        val item = menu().first { it.title.toString() == title }
        rule.runOnUiThread { mode()!!.menu.performIdentifierAction(item.itemId, 0) }
        rule.waitForIdle()
    }

    private fun clipboardText(): String {
        val cm = rule.activity.getSystemService(android.content.ClipboardManager::class.java)
        return cm.primaryClip!!.getItemAt(0).text.toString()
    }

    @Test fun oneWordPillStartsWithCopyThenAskAndCopyPutsExactlyThatWord() {
        show(idleChat())
        select("Alpha bravo")
        val t = titles()
        assertEquals("Copy first", "Copy", t.first())
        assertTrue("Ask in the same toolbar: $t", "Ask in side chat" in t)
        assertTrue("Ask before any process-text item: $t", t.indexOf("Ask in side chat") <= 3)
        press("Copy")
        assertTrue("the clipboard holds the selected word: ${clipboardText()}", clipboardText() in listOf("Alpha", "bravo", "bravo."))
    }

    @Test fun askPressAsksWithIdsAndEndsTheToolbar() {
        show(idleChat())
        select("Alpha bravo")
        press("Ask in side chat")
        assertEquals(1, asked.size)
        val chip = asked.single()
        assertEquals(ChipKind.Selection, chip.kind)
        assertEquals("t1", chip.turnId)
        assertEquals("t1:m0", chip.blockId)
        assertTrue("the asked words are a word of the message: ${chip.text}", chip.text in listOf("Alpha", "bravo", "bravo."))
    }

    @Test fun theAskPressReachesTheSideChatModelOfTheSessionOnScreen() {
        val vm = com.tether.app.ui.TetherViewModel(ChatTestClient())
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        show(idleChat(), viaVm = vm)
        select("Alpha bravo")
        press("Ask in side chat")
        val ui = vm.sideChat.state.value
        assertNotNull("the press opened a side chat", ui)
        assertEquals("s1", ui!!.sourceId)
        assertEquals("t1:m0", ui.seed.chip.blockId)
        assertEquals(ChipKind.Selection, ui.seed.chip.kind)
    }

    @Test fun userMessageSelectionCarriesNoIds() {
        show(idleChat())
        select("Say something")
        press("Ask in side chat")
        assertEquals("", asked.single().turnId)
        assertEquals("", asked.single().blockId)
    }

    @Test fun codeFenceSelectionOffersCopyWithoutAskAndCopiesTheCode() {
        show(idleChat())
        select("val secretValue")
        val t = titles()
        assertEquals("Copy", t.first())
        assertTrue("no Ask on code: $t", "Ask in side chat" !in t)
        press("Copy")
        assertTrue("the clipboard holds code: ${clipboardText()}", clipboardText().isNotBlank() && clipboardText() in "val secretValue = 42")
    }

    @Test fun notOfferedMeansCopyOnly() {
        show(idleChat(), ask = null)
        select("Alpha bravo")
        val t = titles()
        assertEquals("Copy", t.first())
        assertTrue("no Ask: $t", "Ask in side chat" !in t)
    }

    @Test fun waitingKeepsTheItemAndAPressSaysWhyAndKeepsTheSelection() {
        show(runningChat(), ask = SelectionAsk(FORK_WAIT_TEXT) { asked += it })
        select("Alpha bravo")
        assertTrue("Ask stays in the toolbar while waiting: ${titles()}", "Ask in side chat" in titles())
        press("Ask in side chat")
        assertTrue("a waiting press asks nothing", asked.isEmpty())
        rule.onNodeWithText(FORK_WAIT_TEXT, useUnmergedTree = true).assertExists()
        assertTrue("the selection and its toolbar stay: ${titles()}", titles().isNotEmpty())
    }

    @Test @Config(qualifiers = "w840dp-h1280dp-240dpi", shadows = [NoMagnifier::class])
    fun tabletWidthOffersTheSameItems() {
        show(idleChat())
        select("Alpha bravo")
        assertEquals("Copy", titles().first())
        assertTrue("Ask in side chat" in titles())
    }

    // ---- the pure rules ----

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
