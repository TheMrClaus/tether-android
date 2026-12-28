package com.tether.app.ui.usage

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tether.app.client.UsageCall
import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The fixture as a server up to v0.2.45 sends it: a cost total, no per-day cost. */
private fun oldServerJson(): String = UsageFixtures.ANALYTICS_JSON.replace(Regex("(\"cacheCreation\":40000),\"costUSD\":[0-9.]+"), "$1")

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1000dp-h5000dp-420dpi")
class UsageViewStateTest {
    @get:Rule val rule = createComposeRule()

    private var shown: UsageDashboardState? = null
    private var width by mutableStateOf(412.dp)

    private fun page(json: String, env: UsageEnv = UsageFixtures.env): @androidx.compose.runtime.Composable () -> Unit = {
        TetherTheme(ThemeMode.Dark) {
            CompositionLocalProvider(LocalUsageEnv provides env) {
                val state = rememberUsageDashboardState()
                shown = state
                LaunchedEffect(state) { state.onResult(state.range, UsageCall.Ok(UsageFixtures.analytics(json), UsageFixtures.ORIGIN)) }
                Box(Modifier.width(width)) { UsageDashboard(state, onOpenConsole = {}) }
            }
        }
    }

    private fun widen(to: Dp) {
        width = to
        rule.waitForIdle()
    }

    private fun count(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun anOldServerGetsNoCostChart() {
        rule.setContent(page(oldServerJson()))
        assertEquals(0, count("Cost"))
        assertEquals(1, count("Activity"))
        rule.runOnIdle { shown!!.trendMode = TrendMode.Cost }
        rule.onNodeWithText("Tokens").assertIsSelected()
        widen(1000.dp)
        assertEquals(0, count("Cost"))
    }

    @Test
    fun aServerWithDailyCostKeepsIt() {
        rule.setContent(page(UsageFixtures.ANALYTICS_JSON))
        assertEquals(1, count("Cost"))
    }

    @Test
    fun talkBackHearsWhichSwitchIsOn() {
        rule.setContent(page(UsageFixtures.ANALYTICS_JSON))
        rule.onNodeWithText("Tokens").assertIsSelected()
        rule.onNodeWithText("Cost").assertIsNotSelected()
        rule.onNodeWithText("Cost").performClick()
        rule.onNodeWithText("Cost").assertIsSelected()
        rule.onNodeWithText("Tokens").assertIsNotSelected()
    }

    @Test
    fun heatZoneAndSortOutliveATabChange() {
        rule.setContent(page(UsageFixtures.ANALYTICS_JSON))
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Heatmap)).performClick()
        rule.onNodeWithText("Local").performClick()
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Sessions)).performClick()
        rule.onNodeWithText("Turns").performScrollTo().performClick() // off to the right at 412 dp
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Heatmap)).performClick()
        rule.onNodeWithText("Local").assertIsSelected()
        assertEquals(3, shown!!.sortCol)
    }

    @Test
    fun theTrendModeOutlivesTheSwitchToTheWideLayout() {
        rule.setContent(page(UsageFixtures.ANALYTICS_JSON))
        rule.onNodeWithText("Cost").performClick()
        widen(1000.dp)
        rule.onNodeWithText("Cost").assertIsSelected()
        widen(412.dp)
        rule.onNodeWithText("Cost").assertIsSelected()
    }

    @Test
    fun theChoicesOutliveARecreationInAnotherLanguage() {
        val tester = StateRestorationTester(rule)
        tester.setContent(page(UsageFixtures.ANALYTICS_JSON))
        rule.onNodeWithTag(UsageTags.range(UsageRange.All)).performClick()
        rule.onNodeWithText("Activity").performClick()
        rule.runOnIdle {
            shown!!.heatLocal = true
            shown!!.sortCol = 4
            shown!!.sortDesc = false
        }
        val before = shown
        I18n.use("pt-BR") {
            tester.emulateSavedInstanceStateRestore()
            rule.waitForIdle()
            rule.onNodeWithText("Atividade").assertIsSelected()
        }
        val after = shown!!
        assert(before !== after)
        assertEquals(UsageRange.All, after.range)
        assertEquals(TrendMode.Activity, after.trendMode)
        assertEquals(true, after.heatLocal)
        assertEquals(4, after.sortCol)
        assertEquals(false, after.sortDesc)
    }

    @Test
    fun theDeltaPillNamesThePeriodBefore() {
        rule.setContent(page(extendedUsageJson()))
        rule.onAllNodesWithContentDescription("vs prior 30d ($260)", substring = true, useUnmergedTree = true)[0].assertExists()
        I18n.use("pt-BR") {
            assertEquals("+10% em relação aos 30 d anteriores (25 mi)", deltaTitle("+10%", 30.0, "25 mi"))
        }
    }

    @Test
    fun portugueseWords() {
        assertEquals(listOf("7d", "30d"), UsageRange.entries.take(2).map { it.label })
        assertEquals("1 days, peak 5 tokens", chartSpoken(1, 5.0))
        assertEquals("default", accountName("claude:default"))
        assertEquals("xhigh", effortName("xhigh"))
        I18n.use("pt-BR") {
            assertEquals(listOf("7 d", "30 d"), UsageRange.entries.take(2).map { it.label })
            assertEquals("1 dia, pico de 5 tokens", chartSpoken(1, 5.0))
            assertEquals("2 dias, pico de 5 tokens", chartSpoken(2, 5.0))
            assertEquals("padrão", accountName("claude:default"))
            assertEquals("work", accountName("claude:work"))
            assertEquals(
                listOf("Desativado", "Baixo", "Médio", "Alto", "Extra", "Extra alto", "Máximo", "Ultra code", "minimal"),
                listOf("off", "low", "medium", "high", "extra", "xhigh", "max", "ultracode", "minimal").map(::effortName),
            )
            assertEquals("2,1 mi via subagentes · ${UsageFormat.compact(1175.0)} de saída/\u2060turno", averageSub("2,1 mi", 1175.0))
            assertEquals("Gerado em agora · As estimativas de custo cobrem os modelos conhecidos. ", usageFootnote("agora", partial = false))
        }
    }

    @Test
    fun theWidestTableCellIsDrawnWhole() = I18n.use("pt-BR") {
        rule.setContent(page(extendedUsageJson(), UsageFixtures.env.copy(locale = java.util.Locale.forLanguageTag("pt-BR"))))
        rule.onNodeWithTag(UsageTags.tab(UsageTab.Sessions)).performClick()
        for (text in listOf("estimativa indisponível", "900\u00a0mil")) {
            val layouts = mutableListOf<TextLayoutResult>()
            rule.onAllNodesWithText(text, useUnmergedTree = true)[0].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(text, false, layouts.single().isLineEllipsized(0))
        }
    }

    @Test
    fun largePortugueseTextGivesEachLeaderItsOwnRow() {
        var scale by mutableStateOf(1f)
        var language by mutableStateOf("") // drawn again inside each I18n.use
        val content = page(UsageFixtures.ANALYTICS_JSON)
        rule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, scale)) { androidx.compose.runtime.key(language) { content() } }
        }
        fun rows(at: Float, tag: String) = I18n.use(tag) {
            language = tag
            scale = at
            rule.waitForIdle()
            listOf("Harness", "Model", "Agent", "Provider")
                .map { rule.onNodeWithText("${tr(it)}:", useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y }
                .distinct().size
        }
        assertEquals(2, rows(1f, "pt-BR"))
        assertEquals(4, rows(1.15f, "pt-BR"))
        assertEquals(2, rows(1.3f, "en"))
    }

    @Test
    fun theUnprovidedEnvFollowsThePhonesZoneAndAProvidedOneStays() {
        val zone = TimeZone.getDefault()
        var composition by mutableIntStateOf(0)
        var live = 0
        var fixed = 0
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo"))
            rule.setContent {
                androidx.compose.runtime.key(composition) {
                    live = heatOffsetHours(LocalUsageEnv.current.zone, UsageFixtures.NOW.toLong())
                    CompositionLocalProvider(LocalUsageEnv provides UsageFixtures.env) {
                        fixed = heatOffsetHours(LocalUsageEnv.current.zone, UsageFixtures.NOW.toLong())
                    }
                }
            }
            rule.runOnIdle { assertEquals(-3, live) }
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
            composition++
            rule.runOnIdle {
                assertEquals(6, live)
                assertEquals(0, fixed)
            }
        } finally {
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun theLocalHeatOffsetRoundsLikeTheWeb() {
        fun offset(zone: String) = heatOffsetHours(ZoneId.of(zone), UsageFixtures.NOW.toLong())
        assertEquals(6, offset("+05:30"))
        assertEquals(-3, offset("-03:30"))
        assertEquals(-3, offset("-03:00"))
        assertEquals(0, offset("UTC"))
    }
}
