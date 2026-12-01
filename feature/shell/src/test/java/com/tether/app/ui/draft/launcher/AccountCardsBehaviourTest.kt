package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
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

    /** T-A (D3): a one-account usage-reporting harness holds the same block height while usage loads and after it lands. */
    @Test fun oneAccountBlockKeepsItsHeightWhileUsageLoads() {
        val state = mutableStateOf(AccountCardsFixtures.oneLoading())
        rule.setContent { TetherTheme { Box(Modifier.width(380.dp)) { AccountCards(state.value, state.value.defaultAccountKey, {}) } } }
        rule.waitForIdle()
        rule.onNodeWithTag(AccountCardsTags.Caption).assertTextEquals("Reading usage…")
        val loading = rule.onNodeWithTag(AccountCardsTags.Block).getBoundsInRoot().height.value
        state.value = AccountCardsFixtures.oneLoaded()
        rule.waitForIdle()
        rule.onNodeWithTag(AccountCardsTags.Caption).assertTextEquals("Used · 5h / Weekly")
        val loaded = rule.onNodeWithTag(AccountCardsTags.Block).getBoundsInRoot().height.value
        assertTrue("loading block must not be empty", loading > 44f)
        assertEquals("block height loading vs loaded", loaded, loading, 0.5f)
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

    @Test fun captionNamesTheState() {
        show(AccountCardsFixtures.oneUnreported())
        rule.onNodeWithTag(AccountCardsTags.Caption).assertTextEquals("Usage not available")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class AccountCardsBehaviourTest : AccountCardsBehaviourBase()

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class AccountCardsBehaviourFont13Test : AccountCardsBehaviourBase()
