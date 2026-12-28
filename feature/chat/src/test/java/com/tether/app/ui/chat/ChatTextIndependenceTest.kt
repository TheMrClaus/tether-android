package com.tether.app.ui.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.icons.TetherIcons
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
@RunWith(RobolectricTestRunner::class)
class ChatTextIndependenceTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aHubRowIsTaggedByIdNotLabel() {
        rule.setContent {
            TetherTheme(ThemeMode.Dark) {
                androidx.compose.foundation.layout.Column {
                    HubRow(TetherIcons.Shield, SheetRowIds.Mode, "Modo", "Auto") {}
                    UnavailableHubRow(TetherIcons.Brain, SheetRowIds.Effort, "Esforço", "Sem níveis")
                }
            }
        }
        rule.onNodeWithTag("sheet-row-Mode").assertExists()
        rule.onNodeWithTag("sheet-row-Effort").assertExists()
    }

    @Test fun theHandoverNameKeepsItsCasingInAnyWordOrder() {
        val attribution = UserAttribution(UserAttribution.Kind.Prompt, "Passagem de Alpha Lead para cá", "Alpha Lead")
        assertEquals("PASSAGEM DE Alpha Lead PARA CÁ", handoverDrawnLabel(attribution, template = "Passagem de {name} para cá"))
        assertEquals("HANDOVER FROM Alpha Lead", handoverDrawnLabel(UserAttribution(UserAttribution.Kind.Prompt, "Handover from Alpha Lead", "Alpha Lead")))
    }

    /** Each kind's whole phrases read as the web's `pluralize` of its noun did. */
    @Test fun aToolCountIsAWholePhrasePerKind() {
        for (kind in ToolCategory.entries) for (n in listOf(0, 1, 2, 1500)) assertEquals(pluralize(n, kind.noun), kind.counted(n))
    }
}
