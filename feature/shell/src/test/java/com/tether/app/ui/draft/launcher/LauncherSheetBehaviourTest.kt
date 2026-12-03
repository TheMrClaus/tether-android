package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.tether.app.client.DraftComposerModel
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.draft.DraftComposerFrame
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.draft.DraftFixtures
import com.tether.app.ui.draft.DraftSheetActions
import com.tether.app.ui.draft.DraftSheetInputs
import com.tether.app.ui.draft.DraftTestClient
import com.tether.app.ui.draft.draftBrowserInputs
import com.tether.app.ui.draft.workspaceQuickPicks
import com.tether.app.ui.prefs.InMemoryDraftStore
import com.tether.app.ui.theme.TetherTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.floor

/**
 * The launcher frame (spec §2, §7): the prompt box starts at two lines and grows to its cap, the header is 56dp, and
 * the footer holds the one Launch. The real frame, a seeded draft through the real engine, the keyboard injected.
 */
abstract class LauncherSheetBase {
    @get:Rule val rule = createComposeRule()
    private val job = Job()

    @After fun stop() = job.cancel()

    protected fun inputs(text: String, staged: Boolean = false): DraftSheetInputs {
        val model = DraftComposerModel(DraftTestClient(failOnSend = true), InMemoryDraftStore(), CoroutineScope(Dispatchers.Unconfined + job), currentWorkspace = { null })
        model.onOrigin(DraftFixtures.ORIGIN)
        model.refresh()
        model.selectProvider("work")
        model.setText(text)
        val state = model.state.value
        return DraftSheetInputs(
            state,
            draftBrowserInputs(state, DraftFixtures.catalog, DraftFixtures.providers, com.tether.app.ui.chat.IcuJsCollator.forLocale(java.util.Locale.US), 0L),
            workspaceQuickPicks(emptyList(), "", DraftFixtures.ROOT, DraftFixtures.ROOT),
            DraftFixtures.ROOT,
            model.readiness(),
        )
    }

    protected fun show(w: Dp?, h: Dp?, keyboard: Dp, text: String, layout: TetherLayoutClass = TetherLayoutClass.Phone, sheet: Boolean = layout == TetherLayoutClass.Phone) {
        val i = inputs(text)
        rule.setContent {
            TetherTheme {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(keyboard)) {
                    Box(if (w != null && h != null) Modifier.size(w, h) else Modifier.fillMaxSize()) {
                        DraftComposerFrame(i, DraftSheetActions(), layout = layout, sheet = sheet)
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    protected fun bounds(tag: String): DpRect = rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()

    protected fun height(tag: String): Float = bounds(tag).let { it.bottom - it.top }.value

    protected fun count(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size

    protected fun lines(n: Int) = (1..n).joinToString("\n") { "line $it of the message" }
}

/** 412 x 915 at font 1.0. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherPrompt412Test : LauncherSheetBase() {
    /** T-B: the field starts at two lines (48dp at 1.0) and grows with its text, never past the cap. */
    @Test fun promptStartsAtTwoLinesAndGrowsToTheCap() {
        show(null, null, keyboard = 320.dp, text = "")
        assertEquals("two lines when empty", 48f, height(DraftComposerTags.Input), 1f)
    }

    @Test fun aLongerTextGrowsTheFieldButNotPastTheCap() {
        show(null, null, keyboard = 320.dp, text = lines(10))
        val grown = height(DraftComposerTags.Input)
        val cap = floor(0.32 * (915 - 320)).toFloat()
        assertTrue("10 lines grow the field past its two-line minimum: $grown", grown > 48f + 30f)
        assertTrue("the field stays within the cap $cap: $grown", grown <= cap + 0.5f)
    }

    /** T-B: 40 lines with the keyboard up: the field stops at the cap and the foot sits on the keyboard. */
    @Test fun aLongPromptKeepsTheFooterAtTheKeyboardTop() {
        show(null, null, keyboard = 320.dp, text = lines(40))
        val cap = floor(0.32 * (915 - 320)).toFloat()
        assertTrue("the field stays within the cap $cap: ${height(DraftComposerTags.Input)}", height(DraftComposerTags.Input) <= cap + 0.5f)
        val sheet = bounds(DraftComposerTags.Sheet)
        assertEquals("the sheet ends on the keyboard", 915f - 320f, sheet.bottom.value, 0.5f)
        // space-sm (8dp) of padding under the foot's buttons while the keyboard is up.
        assertEquals("the foot ends on the keyboard", 915f - 320f - 8f, bounds(DraftComposerTags.Composer).bottom.value, 0.5f)
        assertTrue("Launch sits above the keyboard", bounds(DraftComposerTags.Send).bottom.value <= 915f - 320f)
    }

    /** The phone sheet is full height: header at the top, the foot on the window's foot without a keyboard. */
    @Test fun theSheetRunsFromTheTopToTheFoot() {
        show(null, null, keyboard = 0.dp, text = "hello")
        assertEquals(0f, bounds(DraftComposerTags.Sheet).top.value, 0.5f)
        assertEquals(915f, bounds(DraftComposerTags.Sheet).bottom.value, 0.5f)
        assertEquals(0f, bounds(DraftComposerTags.Header).top.value, 0.5f)
    }

    /** T-D (phone): exactly one Launch, in the footer; none in the prompt box; no Cancel, no header button. */
    @Test fun phoneHasExactlyOneLaunchInTheFooter() {
        show(null, null, keyboard = 0.dp, text = "hello")
        assertEquals("one Launch", 1, count(DraftComposerTags.Send))
        val send = bounds(DraftComposerTags.Send)
        val foot = bounds(DraftComposerTags.Composer)
        val box = bounds(DraftComposerTags.PromptBox)
        assertTrue("Launch is inside the foot: $send in $foot", send.top >= foot.top && send.bottom <= foot.bottom)
        assertTrue("Launch is outside the prompt box: $send vs $box", send.top >= box.bottom || send.bottom <= box.top)
        assertEquals("no Cancel on the phone", 0, count(DraftComposerTags.Cancel))
        assertEquals("the visible word", 1, rule.onAllNodesWithText("Launch →", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals("no other Launch word anywhere (no header button, none in the box)", 1, rule.onAllNodesWithText("Launch", substring = true, useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}

/** 412 x 915 at font 1.3: two lines are honestly taller. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class LauncherPrompt412Font13Test : LauncherSheetBase() {
    @Test fun twoLinesAreTallerAtFontScale13() {
        show(null, null, keyboard = 320.dp, text = "")
        assertEquals("two lines at 1.3", 62.4f, height(DraftComposerTags.Input), 1.5f)
    }
}

/** 393 x 660 with a 340dp keyboard: the cap is below the box's own minimum, so the field stays at two lines. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h660dp-420dpi")
class LauncherPromptShortPhoneTest : LauncherSheetBase() {
    @Test fun tallKeyboardOnAShortPhone() {
        show(393.dp, 660.dp, keyboard = 340.dp, text = lines(40))
        assertEquals("cap < min: the field stays at its two-line minimum", 48f, height(DraftComposerTags.Input), 0.5f)
        assertEquals("the foot is still on the keyboard", 660f - 340f - 8f, bounds(DraftComposerTags.Composer).bottom.value, 0.5f)
        assertTrue("Launch is on screen above the keyboard", bounds(DraftComposerTags.Send).bottom.value <= 660f - 340f)
    }
}

/** 1280 x 800: the expanded card's footer adds Cancel and the long label. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class LauncherFooterExpandedTest : LauncherSheetBase() {
    @Test fun expandedHasCancelAndTheLongLabel() {
        show(null, null, keyboard = 0.dp, text = "hello", layout = TetherLayoutClass.Expanded, sheet = false)
        assertEquals("Cancel", 1, count(DraftComposerTags.Cancel))
        assertEquals("one Launch", 1, count(DraftComposerTags.Send))
        assertEquals("the long label", 1, rule.onAllNodesWithText("Launch session →", useUnmergedTree = true).fetchSemanticsNodes().size)
        val foot = bounds(DraftComposerTags.Composer)
        val send = bounds(DraftComposerTags.Send)
        val cancel = bounds(DraftComposerTags.Cancel)
        assertTrue("Cancel then Launch", cancel.right <= send.left + 0.6.dp)
        assertTrue("both in the foot", cancel.top >= foot.top && send.bottom <= foot.bottom)
    }
}
