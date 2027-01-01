package com.tether.app.ui.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.tether.app.client.ArchivedPage
import com.tether.app.client.ArchivedRow
import com.tether.app.client.ArchivedSource
import com.tether.app.client.ArchivedVerdict
import com.tether.app.client.ReopenOutcome
import com.tether.app.protocol.model.AgentSession
import com.tether.app.protocol.reduce.ev
import kotlinx.serialization.json.put
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** GH #350: an archived chat on a phone, light and dark: with its bar, with its folder gone, and with waiting messages. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ArchivedChatScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private val session: AgentSession = ComposerFixtures.session.copy(status = "exited", runtimeArchived = true, historyId = null)

    private val answered = ChatFixtures.turn("t1", "Run the test suite and tell me what fails.", "One snapshot test fails; the rest pass.", ComposerFixtures.T_START)

    private fun capture(name: String, verdict: ArchivedVerdict, folded: ChatFixtures.Folded) {
        val source = object : ArchivedSource {
            override suspend fun page(query: String, before: String?): ArchivedPage = ArchivedPage.Ok(listOf(ArchivedRow(session, verdict)), null)
            override suspend fun reopen(sessionId: String): ReopenOutcome = ReopenOutcome.Failed
        }
        val client = ChatTestClient()
        client.show(session, folded, live = false)
        val vm = TetherViewModel(client)
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(
                LocalChatDerivationDispatcher provides kotlinx.coroutines.Dispatchers.Unconfined,
                LocalArchivedSource provides source,
                LocalChatArchived provides true,
            ) {
                TetherTheme(choiceFor(skin)) {
                    val projections by client.projections.collectAsStateWithLifecycle()
                    ChatScreen(vm = vm, session = session, projection = projections[session.id], workspaceRoot = "/w", prefs = prefs, showWorkspaceHeader = true)
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        captureScreenRoboImage(
            "src/test/screenshots/archived-chat/${skin.id}-$name.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    @Test fun bar() = capture("bar", ArchivedVerdict(ok = true), ChatFixtures.fold(*answered))

    @Test fun folderGone() = capture("folder-gone", ArchivedVerdict(ok = false, code = "folder_missing"), ChatFixtures.fold(*answered))

    @Test fun waitingMessages() = capture(
        "waiting",
        ArchivedVerdict(ok = true),
        ChatFixtures.fold(
            *answered,
            ev("queued_message_added", null, ts = ComposerFixtures.T_START) {
                put("queueId", "q1")
                put("text", "Then fix the snapshot test and rerun only that suite.")
            },
            ev("queued_message_added", null, ts = ComposerFixtures.T_START) {
                put("queueId", "q2")
                put("text", "After that, write the release note.")
            },
        ),
    )

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = TetherSkin.entries.map { arrayOf<Any>(it) }
    }
}
