package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.tether.app.client.LauncherHarness
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W10d-A P3: the AccountCards behaviours (T-A and per-behaviour pins), each with a recorded negative control. */
abstract class AccountCardsBehaviourBase {
    @get:Rule val rule = createComposeRule()

    private fun show(h: LauncherHarness, selected: String? = h.defaultAccountKey, columns: Int = PHONE_ACCOUNT_COLUMNS, onSelect: (String) -> Unit = {}) {
        rule.setContent {
            TetherTheme { Box(Modifier.width(380.dp)) { AccountCards(h, selected, onSelect, columns = columns) } }
        }
    }

    /**
     * T-A (D3): a one-account usage-reporting harness holds the same block height while usage loads and after it lands.
     * The height is the FIRST assertion that can fail, so a change that only alters the loading height turns exactly this red.
     */
    @Test fun oneAccountBlockKeepsItsHeightWhileUsageLoads() {
        val state = mutableStateOf(AccountCardsFixtures.oneLoading())
        rule.setContent { TetherTheme { Box(Modifier.width(380.dp)) { AccountCards(state.value, state.value.defaultAccountKey, {}) } } }
        rule.waitForIdle()
        val loading = rule.onNodeWithTag(AccountCardsTags.Block).getBoundsInRoot().height.value
        state.value = AccountCardsFixtures.oneLoaded()
        rule.waitForIdle()
        val loaded = rule.onNodeWithTag(AccountCardsTags.Block).getBoundsInRoot().height.value
        assertEquals("block height loading vs loaded", loaded, loading, 0.5f)
        assertTrue("loading block must not be empty", loading > 44f)
    }

    /** The caption is no longer drawn by the block; the exposed composable carries its text and live-region tag. */
    @Test fun theBlockDrawsNoCaption() {
        show(AccountCardsFixtures.oneLoaded())
        rule.onAllNodesWithTag(AccountCardsTags.Caption).assertCountEquals(0)
    }

    @Test fun theCaptionNamesTheStateAndIsAPoliteLiveRegion() {
        val state = mutableStateOf(AccountCardsFixtures.oneLoading())
        rule.setContent { TetherTheme { AccountsCaption(state.value) } }
        rule.onNodeWithTag(AccountCardsTags.Caption).assertTextEquals("Reading usage…")
            .assert(SemanticsMatcher("polite live region") { it.config.getOrNull(SemanticsProperties.LiveRegion) == androidx.compose.ui.semantics.LiveRegionMode.Polite })
        state.value = AccountCardsFixtures.oneLoaded()
        rule.waitForIdle()
        rule.onNodeWithTag(AccountCardsTags.Caption).assertTextEquals("Used · 5h / Weekly")
        state.value = AccountCardsFixtures.oneUnreported()
        rule.waitForIdle()
        rule.onNodeWithTag(AccountCardsTags.Caption).assertTextEquals("Usage not available")
    }

    @Test fun tappingASelectableCardSelectsItAndMarksItSelected() {
        var picked: String? = null
        val h = AccountCardsFixtures.two()
        val state = mutableStateOf<String?>(h.defaultAccountKey)
        rule.setContent {
            TetherTheme { Box(Modifier.width(380.dp)) { AccountCards(h, state.value, { picked = it; state.value = it }) } }
        }
        rule.onNodeWithTag(AccountCardsTags.card("claude")).assertIsSelected()
        rule.onNodeWithTag(AccountCardsTags.card("work")).assertIsNotSelected().performClick()
        rule.waitForIdle()
        assertEquals("work", picked)
        rule.onNodeWithTag(AccountCardsTags.card("work")).assertIsSelected()
        rule.onNodeWithTag(AccountCardsTags.card("claude")).assertIsNotSelected()
    }

    @Test fun anUnavailableCardIsNotClickableAndIsAnnounced() {
        var picked: String? = null
        show(AccountCardsFixtures.unavailable(), onSelect = { picked = it })
        val old = rule.onNodeWithTag(AccountCardsTags.card("old"))
        old.assertIsNotEnabled().assertContentDescriptionContains("unavailable", substring = true, ignoreCase = true)
        old.performClick()
        rule.waitForIdle()
        assertEquals(null, picked)
    }

    @Test fun cardsAreRadioButtonsAnnouncedWithTheirReadout() {
        show(AccountCardsFixtures.two())
        val node = rule.onNodeWithTag(AccountCardsTags.card("claude"))
        node.assertContentDescriptionContains("5-hour window 12 percent used", substring = true)
        node.assertContentDescriptionContains("Weekly window 25 percent used", substring = true)
        node.assert(SemanticsMatcher("role RadioButton") { it.config.getOrNull(SemanticsProperties.Role) == androidx.compose.ui.semantics.Role.RadioButton })
    }

    @Test fun twoUpWrapCardThreeStartsANewRow() {
        show(AccountCardsFixtures.three())
        val a = rule.onNodeWithTag(AccountCardsTags.card("claude")).getBoundsInRoot()
        val b = rule.onNodeWithTag(AccountCardsTags.card("team4")).getBoundsInRoot()
        val c = rule.onNodeWithTag(AccountCardsTags.card("bigstars")).getBoundsInRoot()
        assertEquals("cards 1 and 2 share a row", a.top.value, b.top.value, 0.5f)
        assertTrue("card 2 is right of card 1", b.left > a.right - 1.dp)
        assertTrue("card 3 starts a new row", c.top > a.bottom)
        assertEquals("card 3 starts at the left edge", a.left.value, c.left.value, 0.5f)
        assertEquals("a half-width card keeps the column width", a.width.value, c.width.value, 0.5f)
        assertEquals("cards in a row share the taller height", a.height.value, b.height.value, 0.5f)
    }

    @Test fun threeColumnsKeepAllThreeOnOneRow() {
        show(AccountCardsFixtures.three(), columns = EXPANDED_ACCOUNT_COLUMNS)
        val a = rule.onNodeWithTag(AccountCardsTags.card("claude")).getBoundsInRoot()
        val c = rule.onNodeWithTag(AccountCardsTags.card("bigstars")).getBoundsInRoot()
        assertEquals(a.top.value, c.top.value, 0.5f)
    }

    @Test fun aLoneCardSpansTheWholeRow() {
        show(AccountCardsFixtures.oneLoaded())
        val block = rule.onNodeWithTag(AccountCardsTags.Block).getBoundsInRoot()
        val card = rule.onNodeWithTag(AccountCardsTags.card("claude")).getBoundsInRoot()
        assertEquals(block.width.value, card.width.value, 0.5f)
    }

    @Test fun everyCardIsAtLeast44dpTall() {
        show(AccountCardsFixtures.three())
        listOf("claude", "team4", "bigstars").forEach {
            assertTrue("$it >= 44dp", rule.onNodeWithTag(AccountCardsTags.card(it)).getBoundsInRoot().height.value >= 44f)
        }
    }

    /** Spoken text (verifier note 1): the limit once, no ", selected" (TalkBack reads the selected state). */
    @Test fun aWarnCardIsSpokenWithTheLimitOnceAndNoSelectedWord() {
        show(AccountCardsFixtures.three(), selected = "team4")
        rule.onNodeWithTag(AccountCardsTags.card("team4")).assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf("Team 4 bigstars, team4. 5-hour window 80 percent used, near limit. Weekly window 10 percent used"),
            ),
        ).assertIsSelected()
    }

    private fun assertSpoken(key: String, expected: String, selected: Boolean = true) {
        val n = rule.onNodeWithTag(AccountCardsTags.card(key))
        n.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(expected)))
        if (selected) n.assertIsSelected()
    }

    private val claude = "Default. 5-hour window 12 percent used. Weekly window 25 percent used"

    @Test fun aSelectedDefaultCardIsSpokenWithoutTheSelectedWord() {
        show(AccountCardsFixtures.two())
        assertSpoken("claude", claude)
    }

    @Test fun anAutoDefaultSingleCardIsSpokenWithoutTheSelectedWord() {
        show(AccountCardsFixtures.oneLoaded())
        assertSpoken("claude", claude)
    }

    @Test fun aLoadingSelectedCardIsSpokenWithoutTheSelectedWord() {
        show(AccountCardsFixtures.oneLoading())
        assertSpoken("claude", "Default. Reading usage")
    }

    @Test fun aSelectedNamedCardIsSpokenWithoutTheSelectedWord() {
        show(AccountCardsFixtures.two(), selected = "work")
        assertSpoken("work", "Work. 5-hour window 40 percent used. Weekly window 61 percent used")
    }

    @Test fun anExpiredSelectedCardKeepsItsStrongerTagOnce() {
        show(AccountCardsFixtures.unavailable(), selected = "exp")
        assertSpoken("exp", "Expired, exp. 5-hour window 3 percent used. Weekly window 4 percent used, sign-in expired")
    }

    @Test fun noCardIsEverSpokenAsSelected() {
        val fixtures = listOf(
            AccountCardsFixtures.two(), AccountCardsFixtures.three(), AccountCardsFixtures.oneLoaded(), AccountCardsFixtures.oneLoading(),
            AccountCardsFixtures.oneUnreported(), AccountCardsFixtures.stale(), AccountCardsFixtures.unavailable(),
        )
        val word = Regex("\\bselected\\b", RegexOption.IGNORE_CASE)
        val state = mutableStateOf(fixtures.first() to fixtures.first().defaultAccountKey)
        rule.setContent { TetherTheme { Box(Modifier.width(380.dp)) { AccountCards(state.value.first, state.value.second, {}) } } }
        fixtures.forEach { h ->
            h.accounts.filter { it.selectable }.forEach { pick ->
                state.value = h to pick.key
                rule.waitForIdle()
                h.accounts.forEach { a ->
                    val d = rule.onNodeWithTag(AccountCardsTags.card(a.key)).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
                    assertTrue("'$d' (selected=${pick.key})", !word.containsMatchIn(d))
                }
            }
        }
    }

    @Test fun anUnavailableCardStillSaysUnavailableOnce() {
        show(AccountCardsFixtures.unavailable())
        val d = rule.onNodeWithTag(AccountCardsTags.card("old")).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertEquals(d, 1, Regex("unavailable", RegexOption.IGNORE_CASE).findAll(d).count())
    }

    // ---- focus (DD B2): a keyboard / D-pad focused card draws the strip's 2dp accent ring at a 2dp offset ----

    private var accentArgb = 0
    private var inputMode: androidx.compose.ui.input.InputModeManager? = null

    private fun showFramed(h: LauncherHarness) = rule.setContent {
        TetherTheme {
            accentArgb = com.tether.app.ui.theme.LocalTetherTokens.current.accent.toArgb()
            inputMode = androidx.compose.ui.platform.LocalInputModeManager.current
            Box(Modifier.padding(12.dp).width(380.dp)) { AccountCards(h, h.defaultAccountKey, {}) }
        }
    }

    private fun ringAbove(tag: String): Boolean {
        val b = rule.onNodeWithTag(tag).getBoundsInRoot()
        val img = rule.onRoot().captureToImage().toPixelMap()
        val d = rule.density.density
        return img[(((b.left.value + b.right.value) / 2f) * d).toInt(), ((b.top.value - 3f) * d).toInt()].toArgb() == accentArgb
    }

    @Test fun aFocusedCardDrawsTheAccentRing() {
        showFramed(AccountCardsFixtures.two())
        val tag = AccountCardsTags.card("work")
        assertTrue("no ring before focus", !ringAbove(tag))
        rule.runOnIdle { inputMode!!.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard) }
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        rule.onNodeWithTag(tag).assertIsFocused()
        assertTrue("2dp accent ring above the focused card", ringAbove(tag))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class AccountCardsBehaviourTest : AccountCardsBehaviourBase()

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class AccountCardsBehaviourFont13Test : AccountCardsBehaviourBase()
