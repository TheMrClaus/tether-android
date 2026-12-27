package com.tether.app.ui.settings

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LanguageSectionTest {
    @get:Rule val compose = createComposeRule()

    private val manager = ApplicationProvider.getApplicationContext<Context>().getSystemService(LocaleManager::class.java)

    private fun show(listed: List<String>) = compose.setContent { TetherTheme { LanguageSection(narrow = true, listed = listed) } }

    private fun row(choice: LanguageChoice) = compose.onNodeWithTag(SettingsPanelTags.language(choice))

    @Test
    fun oneListedLanguageDrawsNothing() {
        show(listOf("en"))
        compose.onNodeWithText("Language").assertDoesNotExist()
        row(LanguageChoice.Device).assertDoesNotExist()
    }

    @Test
    fun theShippedListDrawsTheThreeRows() {
        compose.setContent { TetherTheme { LanguageSection(narrow = true) } }
        compose.onNodeWithText("Language").assertExists()
        LanguageChoice.entries.forEach { row(it).assertExists() }
        compose.onNodeWithText("Português (Brasil)", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aPickIsTheSystemsAppLanguageAndFollowingClearsIt() {
        show(listOf("en", "pt-BR"))
        row(LanguageChoice.Device).assertIsSelected()
        compose.onNodeWithText("Now: English", useUnmergedTree = true).assertExists()

        row(LanguageChoice.Portuguese).performClick()
        compose.waitForIdle()
        assertEquals("pt-BR", manager.applicationLocales.toLanguageTags())
        row(LanguageChoice.Portuguese).assertIsSelected()
        row(LanguageChoice.Device).assertIsNotSelected()

        row(LanguageChoice.Device).performClick()
        compose.waitForIdle()
        assertEquals("", manager.applicationLocales.toLanguageTags())
    }

    @Test
    fun theSelectionIsReadBackFromTheSystem() {
        manager.applicationLocales = LocaleList.forLanguageTags("en")
        show(listOf("en", "pt-BR"))
        row(LanguageChoice.English).assertIsSelected()
    }
}
