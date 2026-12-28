package com.tether.app.ui.overview

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** v199: a running card silent for 30 minutes or more says so; and the words for a turn whose agent process stopped. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class OverviewSilentTurnTest {
    @get:Rule val rule = createComposeRule()

    private fun show(status: String, connected: Boolean = true) {
        val card = OverviewFixtures.cards.first { it.status == "running" }.copy(status = status, silentSince = OverviewFixtures.NOW - 125 * 60_000L)
        val data = OverviewFixtures.populatedData.copy(cards = listOf(card), totalCards = 1)
        rule.setContent { OverviewUnderTest(TetherSkin.Studio, OverviewFixtures.populated.copy(data = data), connected = connected) }
    }

    @Test fun aRunningCardSaysHowLong() {
        show("running")
        rule.onNode(hasText("No output for 2 hours"), useUnmergedTree = true).assertExists()
    }

    @Test fun aCardThatIsNotRunningDoesNot() {
        show("ready")
        rule.onAllNodesWithText("No output for 2 hours", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun anOfflineCopyDoesNot() {
        show("running", connected = false)
        rule.onAllNodesWithText("No output for 2 hours", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun theStoppedProcessWords() {
        val english = "Outcome unknown — the agent process stopped"
        assertEquals(english, OverviewPhrases.attention("outcome_unknown", english))
        I18n.use(I18n.PT_BR) {
            assertEquals("Resultado desconhecido — o processo do agente parou", OverviewPhrases.attention("outcome_unknown", english))
        }
    }
}
