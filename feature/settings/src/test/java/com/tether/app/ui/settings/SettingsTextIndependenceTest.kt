package com.tether.app.ui.settings

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.settings.ClaudeAccountsPresentation.RowId
import com.tether.app.ui.settings.ClaudeAccountsPresentation.Value
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** AI-A1b: logic here reads structure, never the drawn words. Each case hands it other words (pt-BR) and expects the same behaviour. */
@RunWith(RobolectricTestRunner::class)
class SettingsTextIndependenceTest {
    @get:Rule val rule = createComposeRule()

    @Test fun thePrimaryAccountValueIsFoundByRowId() {
        val rows = listOf(
            Value("Primary account", "", "not this one", RowId.SyncMode),
            Value("Conta principal", "", "Claude Code (default)", RowId.PrimaryAccount),
        )
        assertEquals("Claude Code (default)", ClaudeAccountsPresentation.primaryValue(rows))
    }

    @Test fun aStorageGroupIsTaggedByIdNotTitle() {
        rule.setContent { TetherTheme(ThemeMode.Dark) { StorageGroup(StorageTags.GroupHarness, "Pastas das ferramentas") } }
        rule.onNodeWithTag(StorageTags.group("Harness folders")).assertExists()
    }

    @Test fun aGitHubCaptionSplitsAroundTheCommandWhereverItStands() {
        assertEquals(Triple("Reusa o login (", "gh", ")."), captionAroundCommand("Reusa o login (gh)."))
        assertEquals(Triple("Reuses a host ", "gh", " login"), captionAroundCommand("Reuses a host gh login"))
        assertEquals(Triple("Sem comando", "", ""), captionAroundCommand("Sem comando"))
    }
}
