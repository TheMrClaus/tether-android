package com.tether.app.ui.usage

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.usage.UsageFixtures.NOW
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The fixture page with everything the extended readings draw: deltas, savings, accounts, unpriced models. */
internal fun extendedUsageJson(): String = UsageFixtures.ANALYTICS_JSON
    .replaceFirst(
        "{",
        """{"previousPeriod":{"days":30,"sinceDay":"2026-08-01","untilDay":"2026-08-30","tokens":25000000,"costUSD":260,"sessions":40,"turns":1000,"cacheEfficiencyPct":95},
            "byAccount":[{"key":"claude:default","tokens":20000000},{"key":"claude:work","tokens":2100000},{"key":"codex","tokens":5200000}],
            "unpricedModels":[{"key":"qwen3-coder","tokens":30000,"sessions":1},{"key":"kimi-k2","tokens":20000,"sessions":1}],""",
    )
    .replace("\"totals\":{", "\"totals\":{\"cacheSavingsUSD\":1260,\"outputTokensPerTurn\":1175,\"costCoveragePct\":99.8,")
    .replace("\"cacheCreation\":40000}", "\"cacheCreation\":40000,\"costUSD\":17.5}")
    .replace("\"verifier\"", "\"(unspecified)\"")
    .replace("\"cacheRead\":790000,\"cacheCreation\":0,\"costUSD\":0.42", "\"cacheRead\":790000,\"cacheCreation\":0,\"costUSD\":0")

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h5000dp-420dpi")
class UsageExtendedPageTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun englishIsUnchanged() {
        assertEquals("Turns & sessions per day", trendTitle(TrendMode.Activity, phone = false))
        assertEquals("Turns per day", trendTitle(TrendMode.Activity, phone = true))
        assertEquals("Est. cost per day", trendTitle(TrendMode.Cost, phone = true))
        assertEquals("1 days · with 7d avg", trendNote(TrendMode.Cost, 1))
        assertEquals("12 days · turns & sessions", trendNote(TrendMode.Activity, 12))
        assertEquals("cache reads ÷ all input · saved ~$1,260", cacheSub(1260.0))
        assertEquals("saved ~$1,260", cacheSavedSub(1260.0))
        assertEquals("cache reads ÷ all input", cacheSavedSub(0.5))
        assertEquals("2.1M via subagents · 1.2K out/turn", averageSub("2.1M", 1175.0))
        assertEquals("2.1M via subagents", averageSub("2.1M", 0.0))
        assertEquals("(unspecified)", agentName("(unspecified)"))
        assertEquals(
            "Generated now · Cost estimates cover known models. Some models are unpriced. (99.8% of tokens priced; unpriced: a +1)",
            usageFootnote("now", true, "99.8" to "a +1"),
        )
        assertEquals("Hourly token activity, Sunday through Saturday, local time", heatDescription(local = true))
    }

    @Test
    fun portugueseIsDrawn() = I18n.use("pt-BR") {
        rule.setContent {
            TetherTheme(ThemeMode.Dark) {
                CompositionLocalProvider(LocalUsageEnv provides UsageFixtures.env.copy(locale = Locale.forLanguageTag("pt-BR"))) {
                    val state = remember { UsageDashboardState().apply { onResult(range, com.tether.app.client.UsageCall.Ok(UsageFixtures.analytics(extendedUsageJson()), UsageFixtures.ORIGIN)) } }
                    UsageDashboard(state, onOpenConsole = {})
                }
            }
        }
        drawn("economia de ~US$\u00a01.260")
        drawn("via subagentes")
        drawn("Tokens por conta")
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Agents)).performClick()
        drawn("(não especificado)")
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Harness)).performClick()
        drawn("sem preço: qwen3-coder, kimi-k2")
        text("Custo").performClick()
        drawn("Custo estimado por dia")
        drawn("com média de 7 d")
        drawn("Média móvel de 7 d")
        rule.onAllNodesWithContentDescription("Custo estimado por dia")[0].assertExists()
        text("Atividade").performClick()
        drawn("Turnos por dia")
        drawn("Sessões ativas")
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Heatmap)).performClick()
        rule.onNodeWithText("Local").performClick()
        drawn("Atividade por hora (Local)")
        rule.onAllNodesWithContentDescription("Atividade de tokens por hora, de domingo a sábado, horário local")[0].assertExists()
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Sessions)).performClick()
        drawn("toque na coluna para ordenar")
        drawn("Cache lido")
        drawn("Cache gravado")
        drawn("estimativa indisponível")
    }

    private fun text(s: String): SemanticsNodeInteraction = rule.onNodeWithText(s)

    private fun drawn(part: String) {
        check(rule.onAllNodesWithText(part, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()) { "not drawn: $part (now $NOW)" }
    }
}
