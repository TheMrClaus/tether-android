package com.tether.app.ui.usage

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tether.app.client.UsageCall
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.usage.UsageFixtures.ORIGIN
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * P8E (Vector m04 / m05) on a 412dp phone: the tabbed breakdown (one panel at a time, tab semantics as the web's
 * PHONE_TABS), the leaders line, and the Limits engine chips, "N% 5h" badges and subtitle + Refresh row.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h4000dp-420dpi")
class UsageVectorTest {
    @get:Rule val rule = createComposeRule()

    private fun setUp(content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(ThemeMode.Light) { CompositionLocalProvider(LocalUsageEnv provides UsageFixtures.env, content = content) }
        }
        rule.mainClock.advanceTimeBy(100)
        rule.waitForIdle()
    }

    /** On the paused clock the press lands in the first step and composes in the second. */
    private fun advance(ms: Long = 100) {
        repeat(2) {
            rule.mainClock.advanceTimeBy(ms)
            rule.waitForIdle()
        }
    }

    private fun page() = setUp {
        val state = remember { UsageDashboardState().apply { onResult(range, UsageCall.Ok(UsageFixtures.analytics(), ORIGIN)) } }
        UsageDashboard(state, onOpenConsole = {})
    }

    @Test fun theBreakdownIsOneTabPanelAtATimeStartingOnHarness() {
        page()
        UsageTab.entries.forEach { rule.onNodeWithTag(UsageTags.tab(it)).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)) }
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Harness)).assertIsSelected()
        rule.onAllNodesWithTag(UsageTags.card("Tokens by harness")).assertCountEquals(1)
        rule.onAllNodesWithTag(UsageTags.card("Most-used agents")).assertCountEquals(0)
        rule.onAllNodesWithTag(UsageTags.Heatmap).assertCountEquals(0)

        rule.onNodeWithTag(UsageTags.tab(UsageTab.Agents)).performClick()
        advance()
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Agents)).assertIsSelected()
        rule.onAllNodesWithTag(UsageTags.card("Tokens by harness")).assertCountEquals(0)
        rule.onAllNodesWithTag(UsageTags.card("Most-used agents")).assertCountEquals(1)
        rule.onAllNodesWithTag(UsageTags.card("Most-used tools")).assertCountEquals(1)

        rule.onNodeWithTag(UsageTags.tab(UsageTab.Heatmap)).performClick()
        advance()
        rule.onAllNodesWithTag(UsageTags.Heatmap).assertCountEquals(1)
        rule.onAllNodesWithTag(UsageTags.card("Most-used agents")).assertCountEquals(0)

        rule.onNodeWithTag(UsageTags.tab(UsageTab.Sessions)).performClick()
        advance()
        rule.onAllNodesWithTag(UsageTags.Table).assertCountEquals(1)
        rule.onAllNodesWithTag(UsageTags.Heatmap).assertCountEquals(0)
    }

    /** ta-ftsi (usage-dashboard.tsx:507-528): the composition strip is the series legend; the trend card has none of its own. */
    @Test fun theTrendCardHasNoSeparateSeriesLegend() {
        page()
        listOf("Cache read", "Cache write", "Output", "Input").forEach { rule.onAllNodesWithText(it).assertCountEquals(0) }
        // the strip's own legend (label · total) is still there
        rule.onAllNodesWithText("Cache read · ", substring = true).assertCountEquals(1)
    }

    /** ta-ftsi R2 B1 (usage-dashboard.module.css:255-258): on the phone all 24 hour columns and the 0/6/12/18 labels fit the panel, no sideways scroll. */
    @Test fun theHeatmapShowsAll24HourColumnsWithoutScrollingOnThePhone() {
        page()
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Heatmap)).performClick()
        advance()
        val grid = rule.onNodeWithTag(UsageTags.Heatmap).fetchSemanticsNode()
        assertTrue("no sideways scroll", SemanticsActions.ScrollBy !in grid.config)
        // each row (label + 24 equal columns) is laid out inside the panel's width; it was 480dp wide behind a scroll.
        repeat(7) { row ->
            val r = rule.onNodeWithTag(UsageTags.heatRow(row)).fetchSemanticsNode()
            assertTrue("row $row ${r.size.width} within ${grid.size.width}", r.size.width <= grid.size.width)
        }
    }

    /** ta-ftsi R2 B2 (module.css:158-161, :242): the spending-split legend is spread edge to edge with 2.4px row gaps, not left-packed with 12px gaps. */
    @Test fun theCompositionLegendIsSpreadWithTightRows() {
        page()
        val legend = rule.onNodeWithTag(UsageTags.Legend).fetchSemanticsNode().boundsInRoot
        val items = listOf("Cache read · ", "Cache write · ", "Output · ", "Input · ").map { rule.onAllNodesWithText(it, substring = true).onFirst().fetchSemanticsNode().boundsInRoot }
        assertEquals("right edge of the legend is used", legend.right, items.maxOf { it.right }, 12f)
        val rows = items.map { it.top }.distinct().sorted()
        assertTrue("legend wraps to two rows here", rows.size == 2)
        val h = items[0].height
        assertTrue("row step ${rows[1] - rows[0]} vs item $h", rows[1] - rows[0] <= h + 2.4f * 2.625f + 3f)
    }

    /** ta-ftsi R3 (module.css:155-156): the composition strip is 10px tall and sits .35rem (5.6px) above its legend. */
    @Test fun theCompositionStripIs10pxTallWith5p6pxToItsLegend() {
        page()
        val strip = rule.onNodeWithTag(UsageTags.Strip).fetchSemanticsNode().boundsInRoot
        val legend = rule.onNodeWithTag(UsageTags.Legend).fetchSemanticsNode().boundsInRoot
        val d = 2.625f
        assertEquals("strip height", 10f * d, strip.height, 0.6f)
        assertEquals("strip to legend gap", 5.6f * d, legend.top - strip.bottom, 0.6f)
    }

    /** ta-u3ke (module.css:156 `.stack` radius 5px + overflow hidden): the strip's end segments are clipped round, so the outer corner pixel is not segment ink. */
    @Test fun theCompositionStripEndsAreRound() {
        page()
        val img = rule.onNodeWithTag(UsageTags.Strip).captureToImage()
        val mid = img.height / 2
        val ink = img.toPixelMap()[2, mid]
        val corner = img.toPixelMap()[0, 0]
        assertTrue("corner $corner must not be the segment ink $ink (square ends)", corner != ink)
    }

    @Test fun theLeadersLineNamesHarnessModelAgentAndProviderOnThePhone() {
        page()
        rule.onNodeWithTag(UsageTags.Leaders).assertExists()
        listOf("Harness:", "Model:", "Agent:", "Provider:").forEach { rule.onNodeWithText(it).assertExists() }
        rule.onNodeWithTag(UsageTags.Subtitle).assertExists()
    }

    @Test fun theTileFiguresAreSetInTheMonoFamily() {
        var mono: androidx.compose.ui.text.font.FontFamily? = null
        setUp {
            mono = com.tether.app.ui.theme.LocalTetherTypography.current.mono
            val state = remember { UsageDashboardState().apply { onResult(range, UsageCall.Ok(UsageFixtures.analytics(), ORIGIN)) } }
            UsageDashboard(state, onOpenConsole = {})
        }
        val styles = rule.onAllNodes(useUnmergedTree = true, matcher = SemanticsMatcher("tile figure") { n ->
            n.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text == "28.4M"
        }).fetchSemanticsNodes().mapNotNull { n ->
            val out = ArrayList<androidx.compose.ui.text.TextLayoutResult>()
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult)?.action?.invoke(out)
            out.firstOrNull()?.layoutInput?.style
        }
        assertEquals(true, styles.isNotEmpty())
        styles.forEach { assertEquals(mono, it.fontFamily) }
    }

    private class Harness(val accounts: UsageAccountsState)

    private fun limits(activeEntity: String? = null, source: FakeUsageSource = FakeUsageSource()): Harness {
        var h: Harness? = null
        setUp {
            val scope = rememberCoroutineScope()
            val state = remember { UsageAccountsState(scope, { source }, { ORIGIN }, clock = { UsageFixtures.NOW }) }
            h = remember { Harness(state) }
            LaunchedEffect(state) { state.refresh() }
            UsageAccountsContent(
                state,
                onUseCredit = {},
                onUseGrant = {},
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                activeEntity = activeEntity,
            )
        }
        advance()
        return h!!
    }

    @Test fun engineChipsFilterTheCardsAndAllBringsThemBack() {
        limits()
        rule.onNodeWithTag(AccountsTags.chip("all")).assertIsOn()
        rule.onNodeWithText("All (6)").assertExists()
        rule.onNodeWithText("Claude (3)").assertExists()
        rule.onNodeWithText("Codex (1)").assertExists()
        rule.onNodeWithText("DeepSeek (2)").assertExists()
        rule.onAllNodesWithTag(AccountsTags.card("default")).assertCountEquals(1)
        rule.onAllNodesWithTag(AccountsTags.card("codex")).assertCountEquals(1)

        rule.onNodeWithTag(AccountsTags.chip("codex")).performClick()
        advance()
        rule.onNodeWithTag(AccountsTags.chip("codex")).assertIsOn()
        rule.onAllNodesWithTag(AccountsTags.card("default")).assertCountEquals(0)
        rule.onAllNodesWithTag(AccountsTags.card("claude-work")).assertCountEquals(0)
        rule.onAllNodesWithTag(AccountsTags.card("codex")).assertCountEquals(1)

        rule.onNodeWithTag(AccountsTags.chip("claude")).performClick()
        advance()
        rule.onAllNodesWithTag(AccountsTags.card("default")).assertCountEquals(1)
        rule.onAllNodesWithTag(AccountsTags.card("codex")).assertCountEquals(0)

        rule.onNodeWithTag(AccountsTags.chip("all")).performClick()
        advance()
        rule.onAllNodesWithTag(AccountsTags.card("default")).assertCountEquals(1)
        rule.onAllNodesWithTag(AccountsTags.card("codex")).assertCountEquals(1)
    }

    @Test fun anAccountsOwnPageHasNoChipsAndTheListKeepsItsSubtitleAndRefresh() {
        limits(activeEntity = "usage:claude:default")
        rule.onAllNodesWithTag(AccountsTags.Chips).assertCountEquals(0)
        rule.onAllNodesWithTag(AccountsTags.Subtitle).assertCountEquals(0)
    }

    @Test fun theListsFirstRowIsTheSubtitleAndALabelledRefresh() {
        val source = FakeUsageSource()
        limits(source = source)
        rule.onNodeWithTag(AccountsTags.Subtitle).assertExists()
        rule.onNodeWithText("Accounts & reset grants across engines").assertExists()
        rule.onNodeWithText("Refresh").assertExists()
        rule.onNodeWithTag(AccountsTags.Refresh).performClick()
        advance()
        assertEquals("all", source.of("accounts").last().a)
    }

    /** D3-55, usage-accounts-dialog.tsx:855-882: with the phone bar's slot the Refresh key is in the bar and the subtitle row holds only the subtitle. */
    @Test fun onAPhoneTheRefreshKeySitsInTheTitleBarNotOnTheSubtitleRow() {
        val source = FakeUsageSource()
        val slot = com.tether.app.ui.settings.RuntimeDeskBarSlot()
        setUp {
            val scope = rememberCoroutineScope()
            val state = remember { UsageAccountsState(scope, { source }, { ORIGIN }, clock = { UsageFixtures.NOW }) }
            LaunchedEffect(state) { state.refresh() }
            CompositionLocalProvider(com.tether.app.ui.settings.LocalRuntimeDeskBarSlot provides slot) {
                androidx.compose.foundation.layout.Column {
                    androidx.compose.foundation.layout.Box(Modifier.testTag("bar")) { slot.content?.invoke() }
                    UsageAccountsContent(state, onUseCredit = {}, onUseGrant = {}, modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()))
                }
            }
        }
        advance()
        rule.onNodeWithTag(AccountsTags.Subtitle).assertExists()
        rule.onAllNodesWithTag(AccountsTags.Refresh).assertCountEquals(1)
        rule.onNode(hasTestTag(AccountsTags.Refresh) and hasAnyAncestor(hasTestTag("bar"))).assertExists()
        rule.onNodeWithTag(AccountsTags.Refresh).performClick()
        advance()
        assertEquals("all", source.of("accounts").last().a)
    }

    @Test fun aWindowAtOrPastTheUsageToneGetsAHeadBadgeAndAQuietOneGetsNone() {
        limits()
        rule.onNodeWithTag(AccountsTags.badge("default")).assertExists()
        rule.onNodeWithText("91% weekly").assertExists()
        rule.onNodeWithText("78% 5h").assertExists()
        rule.onAllNodesWithTag(AccountsTags.badge("codex")).assertCountEquals(0)
        rule.onAllNodesWithTag(AccountsTags.badge("claude-old")).assertCountEquals(0)
    }
}
