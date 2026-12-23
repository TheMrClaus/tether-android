package com.tether.app.ui.settings

import android.icu.text.BreakIterator
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextLayoutResult
import java.util.Locale
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-c3ie (W24): the account card's wide head follows the web's nowrap row; a narrow native detail pane
 * gives identity/status the full first row and stacks Rename and Check below it. The keys keep their
 * intrinsic, accessible target size, and the plan and Pre-existing tags remain `display: none`
 * (studio.css:344). Through SettingsFrame with the production defaults, as SettingsRowsBandTest.
 */
abstract class AccountCardHeadBase(private val width: Int) {
    private val tmp = TemporaryFolder()
    private val store = PrefsStore(tmp)
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = RuleChain.outerRule(tmp).around(store).around(compose)

    private lateinit var state: SettingsDialogState

    private val detailPaneWidth = if (width >= RuntimeDeskStyle.ExpandedBreakpoint.value) {
        width - RuntimeDeskStyle.DestinationWidth.value.toInt() - RuntimeDeskStyle.EntityWidth.value.toInt() - 1
    } else {
        width
    }
    private val narrowPane = detailPaneWidth <= 640

    private class R(val l: Float, val t: Float, val w: Float, val h: Float) {
        val r get() = l + w
        val b get() = t + h
        val cy get() = t + h / 2f
        override fun toString() = "[$l,$t ${w}x$h]"
    }

    private val d get() = compose.density.density

    private fun SemanticsNodeInteraction.rect(): R {
        val n = fetchSemanticsNode()
        val p = n.positionInRoot
        return R(p.x / d, p.y / d, n.size.width / d, n.size.height / d)
    }

    private fun tag(t: String) = compose.onNodeWithTag(t, useUnmergedTree = true).rect()

    private fun inCard(id: String, text: String) =
        compose.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(ClaudeAccountsTags.card(id))), useUnmergedTree = true).onFirst().rect()

    private fun show(claudeAccounts: ClaudeAccountsBinding = AccountsShot.Loaded.binding()) {
        val stored = runBlocking { store.prefs.preferences.first() }
        state = SettingsDialogState(
            draft = GeneralDraft.of(stored),
            route = RuntimeDeskRoute(
                RuntimeDeskDestinations.Accounts,
                RuntimeDeskEntities.account("claude", "claude-work"),
                RuntimeDeskLevel.Detail,
            ),
        )
        compose.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    SettingsFrame(
                        prefs = store.prefs,
                        state = state,
                        restartRequired = false,
                        currentWorkspace = CURRENT,
                        onClose = {},
                        layout = if (width <= 640) TetherLayoutClass.Phone else TetherLayoutClass.Expanded,
                        initialPreferences = stored,
                        claudeAccounts = claudeAccounts,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun openAccount(id: String, label: String) {
        if (state.route.entity == RuntimeDeskEntities.account("claude", id)) return
        if (width < 768) {
            compose.onNodeWithContentDescription("Back to Accounts", substring = true).performClick()
        }
        compose.onNode(hasText(label) and hasClickAction()).performClick()
        compose.waitForIdle()
        assertEquals(RuntimeDeskEntities.account("claude", id), state.route.entity)
    }

    private fun head(id: String, title: String, keys: List<String>) {
        val card = tag(ClaudeAccountsTags.card(id))
        val titleRect = inCard(id, title)
        val identity = tag(ClaudeAccountsTags.head(id))
        val glyph = tag(ClaudeAccountsTags.glyph(id))
        val pad = if (narrowPane) 16f else 20f
        val rects = keys.map { tag(it) }
        if (narrowPane) {
            assertEquals("$width $id: glyph starts at the card content edge", card.l + pad, glyph.l, 0.5f)
            assertEquals("$width $id: identity follows the glyph by 12", 12f, identity.l - glyph.r, 0.5f)
            assertEquals("$width $id: identity gets the full first-row remainder", card.r - pad, identity.r, 1f)
            val identityBottom = maxOf(glyph.b, identity.b)
            for ((i, key) in rects.withIndex()) {
                assertEquals("$width $id key $i starts 12 below identity", 12f, key.t - identityBottom, 1f)
                assertTrue("$width $id key $i $key does not overlap identity $identity", key.t >= identityBottom)
            }
        } else {
            for ((i, key) in rects.withIndex()) {
                assertTrue("$width $id key $i $key is beside the title $titleRect", key.l >= titleRect.r - 0.5f && key.t < titleRect.b)
                assertEquals("$width $id key $i is centred on the head (glyph $glyph)", glyph.cy, key.cy, 1f)
            }
        }
        // Check ends at the card's content edge; Rename sits 12 before it.
        assertEquals("$width $id: Check ends at the card's content edge (card $card)", card.r - pad, rects.last().r, 1f)
        if (rects.size == 2) assertEquals("$width $id: Rename to Check is 12", 12f, rects[1].l - rects[0].r, 0.5f)
        // Every key keeps its intrinsic width (the same in dp at every width).
        for ((i, key) in rects.withIndex()) {
            val expected = if (keys.size == 2 && i == 0) RENAME_WIDTH else CHECK_WIDTH
            // The same in dp at every width (text rounds to whole pixels per density: 104.8 dp at 420 dpi, 106 at mdpi).
            assertEquals("$width $id key $i keeps its intrinsic width", expected, key.w, 1.5f)
            assertTrue("$width $id key $i keeps its 44dp touch target ($key)", key.h >= 44f - 0.5f)
        }
    }

    @Test fun theHeadSeparatesIdentityAndActionsOnlyWhenNarrow() {
        show()
        head("claude-work", "Claude Code (work)", listOf(ClaudeAccountsTags.rename("claude-work"), ClaudeAccountsTags.check("claude-work")))
        openAccount("claude-default", "Claude Code (default)")
        compose.onNodeWithTag(ClaudeAccountsTags.rename("claude-default"), useUnmergedTree = true).assertDoesNotExist()
        head("claude-default", "Claude Code (default)", listOf(ClaudeAccountsTags.check("claude-default")))
    }

    /** The text layouts drawn in [id]'s head title column, one per Text node (a node may hold several lines). */
    private fun titleLayouts(id: String): List<TextLayoutResult> =
        compose.onAllNodes(
            hasAnyAncestor(hasTestTag(ClaudeAccountsTags.head(id))) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().map { node ->
            val out = ArrayList<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
            out[0]
        }

    private fun breaks(text: String): Set<Int> {
        val it = BreakIterator.getLineInstance(Locale.ROOT)
        it.setText(text)
        return generateSequence(it.first().takeIf { b -> b != BreakIterator.DONE }) { _ -> it.next().takeIf { b -> b != BreakIterator.DONE } }.toSet()
    }

    /**
     * ta-0ssx: `.engine-card { margin: 0 28px 20px }` inside the section's own padding (studio.css:931, 1405), the head 8 + 12 over
     * the body's rule, 4 of padding under it, 17 above and below in a row, rows 5.6 apart and at least 78 (studio.css:853, 938; globals.css:3311).
     */
    @Test fun theCardAndItsRowsHaveTheWebsMetrics() {
        show()
        val id = "claude-work"
        val card = tag(ClaudeAccountsTags.card(id))
        val inset = if (narrowPane) 20f else 28f
        assertEquals("$width: section inset + card inset, left", (width - detailPaneWidth) + 2 * inset, card.l, 0.6f)
        assertEquals("$width: section inset + card inset, right", width - 2 * inset, card.r, 0.6f)
        val rules = compose.onAllNodes(hasTestTag(RowRuleTag) and hasAnyAncestor(hasTestTag(ClaudeAccountsTags.card(id))), useUnmergedTree = true)
        fun rule(i: Int) = rules[i].rect()
        val headBottom = listOf(ClaudeAccountsTags.glyph(id), ClaudeAccountsTags.head(id), ClaudeAccountsTags.check(id)).maxOf { tag(it).b }
        assertEquals("$width: head to rule", 20f, rule(0).t - headBottom, 0.6f)
        val login = tag(ClaudeAccountsTags.login(id))
        val rowTop = rule(0).b + 4f
        val rowBottom = rule(1).t - 5.6f
        assertTrue("$width: the row is at least 78 (${rowBottom - rowTop})", rowBottom - rowTop >= 77f)
        if (narrowPane) {
            assertEquals("$width: 17 over the row's title", 17f, inCard(id, "Sign-in").t - rowTop, 0.8f)
            assertEquals("$width: 17 under the row's keys", 17f, rowBottom - login.b, 0.8f)
        } else {
            assertEquals("$width: the keys sit in the middle of the row", (rowTop + rowBottom) / 2f, login.cy, 0.8f)
        }
    }

    /** The space between the card's bottom edge and the 1dp rule that closes its section. */
    private fun cardToRule(id: String) = tag(ClaudeAccountsTags.Section).b - 1f - tag(ClaudeAccountsTags.card(id)).b

    /** ta-0ssx: on the single-account page the card's own 20 is the whole gap to the rule over Usage, as on the web. */
    @Test fun theCardSitsTwentyOverTheRuleBeforeUsage() {
        show()
        assertEquals("$width: card bottom to the next rule", 20f, cardToRule("claude-work"), 0.6f)
    }

    /** ta-0ssx: with no section under it, the page keeps its end padding below the card's 20. */
    @Test fun withNothingAfterTheCardTheSectionKeepsItsEndPadding() {
        compose.setContent {
            TetherTheme(TetherSkin.Studio.mode) {
                CompositionLocalProvider(LocalSettingsRowsStack provides narrowPane) {
                    ClaudeAccountsHostContent(AccountsShot.Loaded.binding(), narrowPane) {
                        it.Access("claude-work", sectionFollows = false)
                    }
                }
            }
        }
        compose.waitForIdle()
        val end = if (narrowPane) 24f else 28f
        assertEquals("$width: card bottom to the rule", 20f + end, cardToRule("claude-work"), 0.6f)
    }

    @Test fun theGlyphAndIdentityUseTheirAllocatedHeadWidth() {
        show()
        val card = tag(ClaudeAccountsTags.card("claude-work"))
        val glyph = tag(ClaudeAccountsTags.glyph("claude-work"))
        val title = tag(ClaudeAccountsTags.head("claude-work"))
        assertEquals("$width: the glyph is 32 tall at every width ($glyph)", 32f, glyph.h, 0.5f)
        if (narrowPane) {
            assertEquals("$width: the glyph keeps its 32 basis in the identity row", 32f, glyph.w, 0.5f)
            assertEquals("$width: identity reaches the card content edge", card.r - 16f, title.r, 1f)
            assertEquals("$width: identity gets the full remainder", card.w - 2 * 16f - 32f - 12f, title.w, 1f)
            assertEquals("$width: actions start 12 below identity", 12f, tag(ClaudeAccountsTags.rename("claude-work")).t - maxOf(glyph.b, title.b), 1f)
        } else {
            assertEquals("$width: the glyph keeps its 32 basis when the wide head has room", 32f, glyph.w, 0.5f)
            assertEquals("$width: title to Rename is 12", 12f, tag(ClaudeAccountsTags.rename("claude-work")).l - title.r, 0.5f)
        }
        assertTrue("$width: the glyph never grows past 32 ($glyph)", glyph.w <= 32.5f)
        // The title follows the glyph by 12 in both the stacked native row and the wide flex row.
        assertEquals("$width: glyph to title is 12", 12f, title.l - glyph.r, 0.5f)
    }

    @Test fun noTitleOrSmallLineEndsInsideAWord() {
        show()
        for ((id, label) in listOf("claude-work" to "Claude Code (work)", "claude-default" to "Claude Code (default)")) {
            openAccount(id, label)
            val layouts = titleLayouts(id)
            assertTrue("$width $id: the head draws text", layouts.isNotEmpty())
            for (r in layouts) {
                val text = r.layoutInput.text.text
                val ok = breaks(text)
                for (line in 0 until r.lineCount - 1) {
                    assertTrue("$width $id: \"$text\" breaks inside a word at ${r.getLineEnd(line)}", r.getLineEnd(line) in ok)
                }
            }
        }
    }

    @Test fun anAccountIdWordIsDrawnWholeAndUnclipped() {
        show()
        val title = tag(ClaudeAccountsTags.head("claude-work"))
        val email = titleLayouts("claude-work").first { "work@example.com" in it.layoutInput.text.text }
        val text = email.layoutInput.text.text
        val line = (0 until email.lineCount).first { "work@example.com" in text.substring(email.getLineStart(it), email.getLineEnd(it, visibleEnd = true)) }
        val drawn = (email.getLineRight(line) - email.getLineLeft(line)) / d
        assertTrue("$width: the email is on one line, drawn whole and not ellipsized", !email.isLineEllipsized(line))
        assertTrue("$width: drawn $drawn dp is at least the unwrapped ${email.multiParagraph.maxIntrinsicWidth / d} of its own line", drawn > 90f)
        if (width == 412) {
            assertEquals("412: the full status keeps its intact email", "Logged in — work@example.com", text.trim())
            assertTrue("412: and is drawn at its unwrapped width", drawn >= email.multiParagraph.maxIntrinsicWidth / d - 1f)
            assertTrue("412: the full-width identity column contains the full status without overlap ($title)", drawn <= title.w + 1f)
        }
    }

    /**
     * A word wider than its column is drawn whole, never split (the web's `overflow-wrap: normal` on the title).
     * The fixture is this test's own: a "work" account whose label holds one over-long word with no hyphen or slash.
     */
    @Test fun aTitleWordWiderThanItsColumnIsDrawnWholeNotSplit() {
        val word = "(supercalifragilisticsupercalifragilisticsupercalifragilistic)"
        val shot = AccountsShot.Loaded
        val seed = shot.seed()
        val accounts = seed.accounts!!.map { if (it.id == "claude-work") it.copy(label = "Claude Code $word") else it }
        show(ClaudeAccountsBinding(FakeAccounts(), AccountsFixtures.ORIGIN, AccountsFixtures.TIME, initial = seed.copy(accounts = accounts)))
        val column = tag(ClaudeAccountsTags.head("claude-work"))
        val layouts = titleLayouts("claude-work")
        for (r in layouts) {
            val text = r.layoutInput.text.text
            val ok = breaks(text)
            for (line in 0 until r.lineCount - 1) {
                assertTrue("$width: \"$text\" breaks inside a word at ${r.getLineEnd(line)}", r.getLineEnd(line) in ok)
            }
        }
        val holder = layouts.first { word in it.layoutInput.text.text }
        val text = holder.layoutInput.text.text
        val line = (0 until holder.lineCount).first { word in text.substring(holder.getLineStart(it), holder.getLineEnd(it, visibleEnd = true)) }
        assertTrue("$width: the word is not ellipsized", !holder.isLineEllipsized(line))
        val drawn = (holder.getLineRight(line) - holder.getLineLeft(line)) / d
        if (width == 412) {
            // In this squeeze the word has a line of its own (one Text per line), so its intrinsic width is the word's.
            val whole = holder.multiParagraph.maxIntrinsicWidth / d
            assertEquals("412: the word's line is the word alone", word, text.trim())
            assertTrue("412: the word is drawn at $drawn dp, its unwrapped width is $whole", drawn >= whole - 1f)
            assertTrue("412: the word ($drawn dp) is wider than its ${column.w} dp column, so it overflows it whole", drawn > column.w + 20f)
        }
    }

    @Test fun noPlanOrPreExistingTagIsInTheHead() {
        show()
        for ((id, label) in listOf(
            "claude-work" to "Claude Code (work)",
            "claude-default" to "Claude Code (default)",
            "claude-fresh" to "Claude Code (fresh)",
        )) {
            openAccount(id, label)
            compose.onNodeWithTag(ClaudeAccountsTags.plan(id), useUnmergedTree = true).assertDoesNotExist()
            for (text in listOf("Team Premium 5x", "Team Standard", "Pre-existing")) {
                compose.onAllNodes(
                    hasText(text) and hasAnyAncestor(hasTestTag(ClaudeAccountsTags.head(id))),
                    useUnmergedTree = true,
                ).assertCountEquals(0)
            }
        }
    }

    private companion object {
        const val RENAME_WIDTH = 101.5f
        const val CHECK_WIDTH = 91.5f
    }
}

@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w412dp-h915dp-420dpi") class AccountCardHead412Test : AccountCardHeadBase(412)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w560dp-h900dp-mdpi") class AccountCardHead560Test : AccountCardHeadBase(560)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w561dp-h900dp-mdpi") class AccountCardHead561Test : AccountCardHeadBase(561)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w640dp-h900dp-mdpi") class AccountCardHead640Test : AccountCardHeadBase(640)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w641dp-h900dp-mdpi") class AccountCardHead641Test : AccountCardHeadBase(641)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w800dp-h1000dp-mdpi") class AccountCardHead800Test : AccountCardHeadBase(800)
@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w1280dp-h800dp-mdpi") class AccountCardHead1280Test : AccountCardHeadBase(1280)
