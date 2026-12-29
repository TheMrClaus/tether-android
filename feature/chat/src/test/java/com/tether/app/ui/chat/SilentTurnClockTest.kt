package com.tether.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * tth-2cf2: the screen's own clock path. The session row of a turn silent for hours arrives late, with an
 * `updatedAt` as old as `silentSince`; the view model's event-anchored time restarts there. The notice must
 * still say the hours the Overview card says (the device's time of day).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SilentTurnClockTest {
    @get:Rule val rule = createComposeRule()

    @Test fun aTurnOpenedHoursIntoItsSilenceSaysTheHours() {
        val since = System.currentTimeMillis() - (4 * 60 + 10) * 60_000L
        val session = chatSession("s1", historyId = null).copy(status = "running", updatedAt = since, silentSince = since)
        val client = ChatTestClient()
        client.show(session, ComposerFixtures.busy, live = true)
        val vm = TetherViewModel(client)
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalChatDerivationDispatcher provides kotlinx.coroutines.Dispatchers.Unconfined) {
                TetherTheme(choiceFor(TetherSkin.StudioDark)) {
                    val projections by client.projections.collectAsStateWithLifecycle()
                    ChatScreen(vm = vm, session = session, projection = projections[session.id], workspaceRoot = "/w", prefs = prefs)
                }
            }
        }
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
        rule.onNodeWithText("No output for 4 hours").assertExists()
    }
}
