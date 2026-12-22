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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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
 * SELCOPY-3 (WIP): after a row's selection is cleared and its nodes are reused by the LazyColumn, the toolbar must still offer Copy.
 * The rows are the production [SelectableRow] ([ask] = the wrapped Ask row, else the plain SelectionContainer) on the real platform
 * toolbar. Every variant loops [ROUNDS] times; a failure names the variant, the round, the menu titles and the selected texts.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", shadows = [NoMagnifier::class])
class SelectionStaleRowTest(private val ask: Boolean) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val layer = SelectionAskLayer()
    private var offered by mutableStateOf(true)
    private var sheet by mutableStateOf(false)
    private var rows by mutableIntStateOf(ROWS)
    private var variant = ""
    private var round = 0

    private fun show() {
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                val state = rememberLazyListState()
                CompositionLocalProvider(LocalSelectionAskLayer provides if (ask && offered) layer else null) {
                    LazyColumn(Modifier.fillMaxSize().testTag(LIST), state = state) {
                        items(rows, key = { it }, contentType = { "row" }) { i ->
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
        if (!ask || !offered) "n/a (plain SelectionContainer has no SelectionState)"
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
            press("Copy")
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

    @Test fun scrolledAwayWithTheSelection() = loop("scroll-away-selected") { }

    @Test fun clearedByTapThenReused() = loop("tap-clear") { tapClear(it) }

    @Test fun clearedByCopyThenReused() = loop("copy-clear") { press("Copy") }

    @Test fun selectAllThenTapThenReused() = loop("select-all-tap") {
        press("Select all")
        tapClear(it)
    }

    @Test fun sheetOpenedAndClosedOverTheSelection() = loop("sheet") {
        scrollTo(0)
        sheet = true
        settle()
        sheet = false
        settle()
    }

    /** The 13x order: selection, scrolled to the top, sheet opened and closed, back to the bottom. */
    @Test fun theStaleRowOrder() = loop("13x-order") {
        scrollTo(0)
        sheet = true
        settle()
        sheet = false
        settle()
        scrollTo(rows - 1)
    }

    @Test fun aNewRowArrivesWhileSelected() = loop("new-row") {
        rows += 1
        settle()
    }

    /** askOffer null -> non-null (-> wait changes only the chip, not the row, so it has no step of its own). */
    @Test fun theOfferGoesAndComesBack() = loop("offer-toggle") {
        offered = false
        settle()
        offered = true
        settle()
    }

    companion object {
        private const val LIST = "stale-list"
        private const val ROWS = 60
        private const val LONG = 40
        private const val ROUNDS = 10

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "ask={0}")
        fun params(): List<Array<Any>> = listOf(arrayOf<Any>(true), arrayOf<Any>(false))
    }
}
