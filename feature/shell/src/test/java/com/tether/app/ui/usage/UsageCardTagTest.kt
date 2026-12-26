package com.tether.app.ui.usage

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
@RunWith(RobolectricTestRunner::class)
class UsageCardTagTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aCellIsTaggedByIdNotTitle() {
        rule.setContent { TetherTheme(ThemeMode.Dark) { Cell(UsageCardIds.TokensByHarness, "Tokens por ferramenta", null) {} } }
        rule.onNodeWithTag(UsageTags.card("Tokens by harness")).assertExists()
    }
}
