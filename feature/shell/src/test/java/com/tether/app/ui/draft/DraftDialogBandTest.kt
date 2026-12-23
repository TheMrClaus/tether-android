package com.tether.app.ui.draft

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsFocused
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.LocalTetherTokens
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.tether.app.client.DraftComposerModel
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.prefs.InMemoryDraftStore
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.tokensFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.min

/**
 * `.draft-dialog` as the web draws it: below 48rem the full window (launcher-frame.css:319), from 768 the centred card
 * `min(51rem, 100vw - 3rem)` wide, at most `100dvh - 3rem` tall (:9-10), so 816 from 864 up. The frame alone with its
 * defaults, one class per width, in a window of that width (computed in the web: 752 at 800, 816 at 1024).
 * The edge: Classic square and bare when full (:326-327), 1dp `--border` and `--r-dialog` as a card (:11-12); Glass 1dp
 * `--glass-border` and `--r-glass-dialog` (20px) in both (app/liquid-glass.css:425-426).
 */
abstract class DraftDialogBandBase(private val width: Int) {
    @get:Rule val rule = createComposeRule()
    private val job = Job()
    private lateinit var tokens: TetherTokens

    @After fun stop() = job.cancel()

    private fun show(style: VisualStyle, handover: Boolean = false) {
        rule.setContent {
            TetherTheme(style = style) {
                tokens = LocalTetherTokens.current
                val inputs = if (handover) draftInputs(job, handoverState()) else draftInputs(job)
                Box(Modifier.fillMaxSize()) { DraftComposerFrame(inputs, DraftSheetActions()) }
            }
        }
        rule.waitForIdle()
    }

    private fun assertFrame() {
        val sheet = rule.onNodeWithTag(DraftComposerTags.Sheet).getBoundsInRoot()
        val root = rule.onRoot().getBoundsInRoot()
        if (width < 768) {
            assertEquals("the window's head", 0f, sheet.top.value, 0.5f)
            assertEquals("the window's foot", root.bottom.value, sheet.bottom.value, 0.5f)
            assertEquals(0f, sheet.left.value, 0.5f)
            assertEquals("full width", width.toFloat(), sheet.width.value, 0.5f)
        } else {
            val card = min(816, width - 48).toFloat()
            assertEquals("min(816, W - 48)", card, sheet.width.value, 0.5f)
            assertEquals("centred", (width - card) / 2f, sheet.left.value, 0.5f)
            assert(sheet.height.value <= root.bottom.value - 48f + 0.5f) { "at most 100dvh - 3rem: $sheet in $root" }
            assertEquals("centred", root.bottom.value - sheet.bottom.value, sheet.top.value, 1f)
        }
    }

    private fun edge() = rule.onNodeWithTag(DraftComposerTags.Sheet).fetchSemanticsNode().config[DraftSheetEdgeKey]

    @Test fun theFrameIsFullBelow48remAndACardFromThere() {
        show(VisualStyle.LiquidGlass)
        assertFrame()
        rule.onNodeWithText(DRAFT_SUBTITLE).assertExists()
        // The title follows the Close target (spec section 2): bar padding (4 / 12dp, keyed at 48rem) + the 48dp target + a 4dp gap.
        val sheet = rule.onNodeWithTag(DraftComposerTags.Sheet).getBoundsInRoot()
        val title = rule.onAllNodesWithText(DRAFT_TITLE)[0].getBoundsInRoot()
        assertEquals("title inset", if (width < 768) 56f else 64f, title.left.value - sheet.left.value, 0.5f)
    }

    /** The handover sheet is the same `.draft-dialog` (dashboard.tsx:2952, `is-handover` changes no frame rule). */
    @Test fun theHandoverSheetTakesTheSameFrame() {
        show(VisualStyle.LiquidGlass, handover = true)
        assertFrame()
    }

    @Test fun glassEdge() {
        show(VisualStyle.LiquidGlass)
        // `--glass-border` (app/studio.css:192): the token export carries the web's value in its Classic sets.
        val sky = tokensFor(TetherSkin.Studio, VisualStyle.Classic).css.glassBorder
        assertEquals(DraftSheetEdge(20.dp, CssBorder(1.dp, sky)), edge())
    }

    @Test fun classicEdge() {
        show(VisualStyle.Classic)
        val expected = if (width < 768) DraftSheetEdge(0.dp, null) else DraftSheetEdge(tokens.css.rDialog, CssBorder(1.dp, tokens.css.border))
        assertEquals(expected, edge())
    }
}

internal fun handoverState() = com.tether.app.client.HandoverDraftState(sourceId = "s1", sourceName = "Fix the sidebar", hint = "Fix the sidebar 2")

@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w390dp-h1024dp-mdpi") class DraftDialogBandW390Test : DraftDialogBandBase(390)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w639dp-h1024dp-mdpi") class DraftDialogBandW639Test : DraftDialogBandBase(639)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w640dp-h1024dp-mdpi") class DraftDialogBandW640Test : DraftDialogBandBase(640)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w641dp-h1024dp-mdpi") class DraftDialogBandW641Test : DraftDialogBandBase(641)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w700dp-h1024dp-mdpi") class DraftDialogBandW700Test : DraftDialogBandBase(700)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w767dp-h1024dp-mdpi") class DraftDialogBandW767Test : DraftDialogBandBase(767)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w768dp-h1024dp-mdpi") class DraftDialogBandW768Test : DraftDialogBandBase(768)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w800dp-h1024dp-mdpi") class DraftDialogBandW800Test : DraftDialogBandBase(800)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w864dp-h1024dp-mdpi") class DraftDialogBandW864Test : DraftDialogBandBase(864)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w1024dp-h1024dp-mdpi") class DraftDialogBandW1024Test : DraftDialogBandBase(1024)

/**
 * The docked sheet's keyboard and nav-bar handling is the docked sheet's: with the keyboard up (and a 3-button
 * nav bar) the card above 640 keeps the web's 12 dp composer padding and the sheet at 640 keeps its docked values
 * (space-sm over the keyboard, max(12, nav bar) without one). W10d-A: the prompt field is two lines (48 dp) in every case.
 */
abstract class DraftDockInsetBase(private val keyboard: Dp, private val nav: Dp) {
    @get:Rule val rule = createComposeRule()
    private val job = Job()

    @After fun stop() = job.cancel()

    /** The composer's bottom padding and the well's height, with the keyboard and the nav bar injected. */
    protected fun measure(): Pair<Float, Float> {
        var view: android.view.View? = null
        rule.setContent {
            view = LocalView.current
            TetherTheme {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(keyboard)) {
                    Box(Modifier.fillMaxSize()) { DraftComposerFrame(draftInputs(job), DraftSheetActions()) }
                }
            }
        }
        rule.waitForIdle()
        // After the first composition: Compose installs its insets listener on the view then.
        val px = (nav.value * view!!.resources.displayMetrics.density).toInt()
        val bar = androidx.core.graphics.Insets.of(0, 0, 0, px)
        rule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view!!,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), bar)
                    .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars(), bar)
                    .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
                    .build(),
            )
        }
        rule.waitForIdle()
        val sheet = rule.onNodeWithTag(DraftComposerTags.Sheet).getBoundsInRoot()
        val composer = rule.onNodeWithTag(DraftComposerTags.Composer).getBoundsInRoot()
        val well = rule.onNodeWithTag(DraftComposerTags.Input).getBoundsInRoot()
        return (sheet.bottom - composer.bottom).value to well.height.value
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w700dp-h1024dp-mdpi")
class DraftDockInsets700Test : DraftDockInsetBase(keyboard = 300.dp, nav = 48.dp) {
    /** 700 is the full window now (launcher-frame.css:319), so it keeps the full form's values, not a card's. */
    @Test fun theFullFormAt700KeepsItsDockedValues() {
        val (bottomPadding, well) = measure()
        assertEquals("space-sm over the keyboard", 8f, bottomPadding, 0.5f)
        assertEquals("prompt field: two lines", 48f, well, 0.5f)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w640dp-h1024dp-mdpi")
class DraftDockInsets640Test : DraftDockInsetBase(keyboard = 300.dp, nav = 48.dp) {
    @Test fun theDockedSheetKeepsItsDockedValues() {
        val (bottomPadding, well) = measure()
        assertEquals("space-sm over the keyboard", 8f, bottomPadding, 0.5f)
        assertEquals("prompt field: two lines with the keyboard up", 48f, well, 0.5f)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w640dp-h1024dp-mdpi")
class DraftDockNavInset640Test : DraftDockInsetBase(keyboard = 0.dp, nav = 48.dp) {
    /** Proves the injection works: the docked sheet clears the nav bar, 48 dp, where max(12, 0) would be 12. */
    @Test fun theDockedSheetClearsTheNavBar() {
        val (bottomPadding, well) = measure()
        assertEquals("max(space-md, nav bar)", 48f, bottomPadding, 0.5f)
        assertEquals("prompt field: two lines", 48f, well, 0.5f)
    }
}

/** A short wide window (a landscape phone): the card stays inside `100dvh - 3rem` of what the nav bar leaves. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w844dp-h390dp-mdpi")
class DraftCardNavInsetTest : DraftDockInsetBase(keyboard = 0.dp, nav = 48.dp) {
    @Test fun theCardStaysAboveTheNavBar() {
        measure()
        val sheet = rule.onNodeWithTag(DraftComposerTags.Sheet).getBoundsInRoot()
        assertEquals("100dvh - 3rem", 390f - 48f - 48f, sheet.height.value, 0.5f)
        assertEquals("24 above the nav bar", 390f - 48f - 24f, sheet.bottom.value, 0.5f)
    }
}

/** launcher-frame.css:383 (`data-layout="phone"`, draft-composer.tsx:258): with the keyboard up the card is the full form. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class DraftWideKeyboardTest {
    @get:Rule val rule = createComposeRule()
    private val job = Job()
    private val keyboard = androidx.compose.runtime.mutableStateOf(0.dp)

    @After fun stop() = job.cancel()

    private fun show() {
        rule.setContent {
            TetherTheme {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(keyboard.value)) {
                    Box(Modifier.fillMaxSize()) { DraftComposerFrame(draftInputs(job, v151 = true), DraftSheetActions()) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun raise() {
        keyboard.value = 300.dp
        rule.waitForIdle()
    }

    @Test fun theKeyboardTurnsTheCardIntoTheFullForm() {
        show()
        assertEquals(816f, rule.onNodeWithTag(DraftComposerTags.Sheet).getBoundsInRoot().width.value, 0.5f)
        raise()
        val sheet = rule.onNodeWithTag(DraftComposerTags.Sheet).getBoundsInRoot()
        assertEquals(1280f, sheet.width.value, 0.5f)
        assertEquals("on the keyboard", 500f, sheet.bottom.value, 0.5f)
    }

    /** The change of form must not drop the field that raised the keyboard (it would close it again). */
    @Test fun thePromptKeepsFocus() = keepsFocus(DraftComposerTags.Input)

    @Test fun theNameFieldKeepsFocus() = keepsFocus(DraftComposerTags.NameField)

    private fun keepsFocus(tag: String) {
        show()
        val node = rule.onNodeWithTag(tag, useUnmergedTree = true)
        // The prompt is pinned under the scroll; the name field lies in it.
        if (tag == DraftComposerTags.NameField) node.performScrollTo()
        node.performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(tag, useUnmergedTree = true).assertIsFocused()
        raise()
        rule.onNodeWithTag(tag, useUnmergedTree = true).assertIsFocused()
    }
}

internal fun draftInputs(job: Job, handover: com.tether.app.client.HandoverDraftState? = null, v151: Boolean = false): DraftSheetInputs {
    val model = DraftComposerModel(DraftTestClient(failOnSend = true), InMemoryDraftStore(), CoroutineScope(Dispatchers.Unconfined + job), currentWorkspace = { null })
    model.onOrigin(DraftFixtures.ORIGIN)
    model.refresh()
    model.selectProvider("work")
    model.setText("Summarize the README.")
    val state = model.state.value.copy(handover = handover)
    return DraftSheetInputs(
        state, draftBrowserInputs(state, DraftFixtures.catalog, DraftFixtures.providers, com.tether.app.ui.chat.IcuJsCollator.forLocale(java.util.Locale.US), 0L),
        workspaceQuickPicks(emptyList(), "", DraftFixtures.ROOT, DraftFixtures.ROOT), DraftFixtures.ROOT, model.readiness(), v151 = v151,
    )
}
