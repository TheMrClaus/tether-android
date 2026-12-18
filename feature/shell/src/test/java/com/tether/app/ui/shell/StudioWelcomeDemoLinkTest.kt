package com.tether.app.ui.shell

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D1-22: the web's "Explore the interactive demo" link (studio-welcome.tsx:42, `/web#demo` on the server), ported with its behaviour. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class StudioWelcomeDemoLinkTest {
    @get:Rule val compose = createComposeRule()
    private val opened = mutableListOf<String>()
    private val uri = object : UriHandler { override fun openUri(uri: String) { opened += uri } }

    @Test fun theLinkIsOnTheWelcomeAndOpensTheServersDemoPage() {
        compose.setContent {
            TetherTheme(ThemeMode.Light) {
                CompositionLocalProvider(LocalUriHandler provides uri) {
                    StudioWelcome(true, emptyList(), onNewSession = {}, onOpenWorkspace = {}, expanded = false, demoUrl = "https://tether.example.test/web#demo")
                }
            }
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag(StudioWelcomeTags.DemoLink, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithTag(StudioWelcomeTags.DemoLink, useUnmergedTree = true).performScrollTo().performClick()
        assertEquals(listOf("https://tether.example.test/web#demo"), opened)
    }

    @Test fun theEmptyStageIsOnlyTheStudioWelcomeNeverTheLegacyCard() {
        compose.setContent {
            TetherTheme(ThemeMode.Light) {
                EmptyWorkspace(EmptyStage.Welcome(true, emptyList()), onStartSession = {})
            }
        }
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithTag(StudioWelcomeTags.Root, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithTag(ShellTags.EmptyWorkspace, useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }
}
