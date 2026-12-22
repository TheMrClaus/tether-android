package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Rows the LazyColumn reuses keep their own callout: after a selection ends and other rows take over the nodes, a new selection
 * offers Copy and Copy puts that row's word on the clipboard. The rows are the production [SelectableRow] ([ask] = the wrapped Ask
 * row, else the plain SelectionContainer) on the real platform toolbar. A failure names the round, the menu titles and the texts.
 *
 * The v2 compose rule is what makes this bite: its dispatcher queues, as on a device, so the ended toolbar still sees the cleared
 * selection and foundation's toolbar node caches "Select all" only; the v1 (unconfined) rule ends it at once and hides the fault.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
class SelectionStaleRowTest(private val ask: Boolean) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val layer = SelectionAskLayer()
    private var sheet by mutableStateOf(false)
    private var variant = ""
    private var round = 0

    private fun show() {
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                val state = rememberLazyListState()
                CompositionLocalProvider(LocalSelectionAskLayer provides if (ask) layer else null) {
                    LazyColumn(Modifier.fillMaxSize().testTag(LIST), state = state) {
                        items(ROWS, key = { it }, contentType = { "row" }) { i ->
                            Box(Modifier.padding(vertical = 24.dp)) {
                                SelectableRow(AskTarget("t$i", "t$i:m0")) {
                                    Text(if (i == LONG) longReply() else "row$i alpha bravo charlie", Modifier.fillMaxWidth())
                                }
                            }
                        }
                    }
                }
                if (sheet) Dialog(onDismissRequest = { sheet = false }) { Box(Modifier.size(200.dp).height(200.dp).testTag("sheet")) }
            }
        }
        rule.waitForIdle()
    }

    private fun longReply() = (1..6).joinToString("\n\n") { "Paragraph $it: golf hotel india juliett kilo lima." } + "\n\nmike november oscar."

    private fun mode(): android.view.ActionMode? {
        val decor = rule.activity.window.decorView
        val f = decor.javaClass.getDeclaredField("mFloatingActionMode").apply { isAccessible = true }
        return f.get(decor) as android.view.ActionMode?
    }

    private fun titles(): List<String> = mode()?.menu?.let { m -> (0 until m.size()).map { m.getItem(it).title.toString() } }.orEmpty()

    private fun selectedTexts(): String =
        if (!ask) "n/a (plain SelectionContainer has no SelectionState)"
        else layer.active?.selection?.selectedTexts?.map { it.text }?.toString() ?: "no active ask row"

    private fun where() = "variant=$variant ask=$ask round=$round titles=${titles()} selectedTexts=${selectedTexts()}"

    private fun settle() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
    }

    private fun scrollTo(index: Int) {
        rule.onNodeWithTag(LIST).performScrollToIndex(index)
        settle()
    }

    /** Long-press the first word of row [index] and require Copy. */
    private fun selectAndAssertCopy(index: Int) {
        scrollTo(index)
        val text = if (index == LONG) "Paragraph 1:" else "row$index alpha"
        rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performTouchInput { longClick(topLeft + Offset(24f, 20f)) }
        runCatching { rule.waitUntil(20_000) { mode() != null && titles().isNotEmpty() } }
            .onFailure { throw AssertionError("no toolbar at row $index: ${where()}", it) }
        settle()
        if ("Copy" !in titles()) throw AssertionError("no Copy at row $index: ${where()}")
    }

    /** Copy must put the word selected in row [index] on the clipboard: a menu kept from another row's manager would not. */
    private fun copyAndAssert(index: Int) {
        val board = rule.activity.getSystemService(android.content.ClipboardManager::class.java)
        rule.runOnUiThread { board.setPrimaryClip(android.content.ClipData.newPlainText("", "none")) }
        press("Copy")
        val got = board.primaryClip?.getItemAt(0)?.text?.toString()
        val want = if (index == LONG) "Paragraph" else "row$index"
        if (got != want) throw AssertionError("Copy at row $index put '$got', want '$want': ${where()}")
    }

    private fun press(title: String) {
        val item = mode()?.menu?.let { m -> (0 until m.size()).map { m.getItem(it) }.firstOrNull { it.title.toString() == title } }
            ?: throw AssertionError("no '$title' to press: ${where()}")
        rule.runOnUiThread { mode()!!.menu.performIdentifierAction(item.itemId, 0) }
        settle()
    }

    /** A tap at the end of the row's first line: the container's own clear. */
    private fun tapClear(index: Int) {
        val text = if (index == LONG) "Paragraph 1:" else "row$index alpha"
        rule.onNodeWithText(text, substring = true, useUnmergedTree = true).performTouchInput { down(topRight + Offset(-8f, 20f)); up() }
        settle()
    }

    /** Far away and back, then select in the row, in its neighbours and in far rows: reused nodes may land on any of them. */
    private fun awayBackAndAssert(index: Int) {
        for (far in listOf(ROWS - 10, 0, ROWS - 1)) scrollTo(far)
        for (target in listOf(index, 1, 3, ROWS - 3)) {
            selectAndAssertCopy(target)
            copyAndAssert(target)
        }
    }

    private fun loop(name: String, disturb: (Int) -> Unit) {
        variant = name
        show()
        for (r in 1..ROUNDS) {
            round = r
            selectAndAssertCopy(LONG)
            disturb(LONG)
            awayBackAndAssert(LONG)
        }
    }

    @Test fun clearedByTapThenReused() = loop("tap-clear") { tapClear(it) }

    /** Selection, scrolled to the top, a sheet opened and closed, back to the bottom. */
    @Test fun scrolledAwayUnderASheetThenReused() = loop("sheet-and-jump") {
        scrollTo(0)
        sheet = true
        settle()
        sheet = false
        settle()
        scrollTo(ROWS - 1)
    }

    /** The fresh key per reused row must not move what a row saves (a tool card's open state): it survives scrolling away. */
    @Test fun whatARowSavesSurvivesScrollingAway() {
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                LazyColumn(Modifier.fillMaxSize().testTag(LIST), state = rememberLazyListState()) {
                    items(ROWS, key = { it }, contentType = { "row" }) { i ->
                        SelectableRow(if (ask) AskTarget("t$i", "t$i:m0") else null) {
                            var opened by rememberSaveable { mutableStateOf(false) }
                            Text("row$i opened=$opened", Modifier.fillMaxWidth().padding(vertical = 24.dp).clickable { opened = true })
                        }
                    }
                }
            }
        }
        rule.onNodeWithText("row2 opened=false").performClick()
        scrollTo(ROWS - 1)
        scrollTo(2)
        rule.onNodeWithText("row2 opened=true").assertExists()
    }

    companion object {
        private const val LIST = "stale-list"
        private const val ROWS = 60
        private const val LONG = 40
        private const val ROUNDS = 3

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "ask={0}")
        fun params(): List<Array<Any>> = listOf(arrayOf<Any>(true), arrayOf<Any>(false))
    }
}
