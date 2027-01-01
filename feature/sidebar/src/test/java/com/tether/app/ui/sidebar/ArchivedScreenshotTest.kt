package com.tether.app.ui.sidebar

import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tether.app.client.ArchivedPage
import com.tether.app.client.ArchivedRow
import com.tether.app.client.ArchivedSource
import com.tether.app.client.ArchivedVerdict
import com.tether.app.client.ReopenOutcome
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** GH #350: a search with archived matches and the "Archived chats" sheet on a phone, light and dark. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ArchivedScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private fun chat(id: String, name: String, cwd: String = SidebarFixtures.APP) = AgentSession(
        id = id, provider = "claude", name = name, cwd = cwd, status = "exited",
        startedAt = SidebarFixtures.NOW, updatedAt = SidebarFixtures.NOW, runtimeArchived = true,
    )

    private fun capture(name: String) {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        captureScreenRoboImage(
            "src/test/screenshots/archived/${skin.id}-$name.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    @Test fun searchWithArchivedMatches() {
        val old = listOf(
            chat("a1", "Readme cleanup before the release"),
            chat("a2", "Move the readme examples into their own folder and check every link"),
        )
        val state = SidebarFixtures.state(SidebarFixtures.drawerSessions + old, query = "readme").copy(archivedListed = true, archivedSessions = old)
        rule.mainClock.autoAdvance = false
        rule.setContent { SidebarUnderTest(skin, state, TetherLayoutClass.Phone, SidebarUiSeed(), SidebarActions(onCollapse = {}, onOpenGlobalSearch = {})) }
        capture("search")
    }

    @Test fun sheetWithReopenAndAGoneFolder() {
        val source = object : ArchivedSource {
            override suspend fun page(query: String, before: String?): ArchivedPage = ArchivedPage.Ok(
                listOf(
                    ArchivedRow(chat("a1", "Readme cleanup before the release"), ArchivedVerdict(ok = true)),
                    ArchivedRow(chat("a2", "Login redirect loop", SidebarFixtures.ROOT + "/old-service"), ArchivedVerdict(ok = false, code = "folder_missing")),
                    ArchivedRow(chat("a3", "Release checklist"), ArchivedVerdict(ok = false, code = "handed_off", successor = "s9")),
                ),
                "1:a3",
            )
            override suspend fun reopen(sessionId: String): ReopenOutcome = ReopenOutcome.Failed
        }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TetherTheme(choiceFor(skin), VisualStyle.LiquidGlass) {
                ArchivedSheet(source, SidebarFixtures.ROOT, SidebarFixtures.NOW, onOpen = {}, onDismiss = {})
            }
        }
        capture("sheet")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
