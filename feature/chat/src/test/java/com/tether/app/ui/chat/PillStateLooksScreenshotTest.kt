package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.TetherStatusPill
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W126: the header / phone bar pill for a session working in background and for a failed one, in one picture. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class PillStateLooksScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val now = 1_000_000L

    private fun session(state: String, reason: String? = null) = AgentSession(
        id = "s", provider = "claude", name = "s", cwd = "/w", status = "ready", startedAt = 1, updatedAt = 1,
        activity = JsonObject(
            buildMap {
                put("state", JsonPrimitive(state))
                put("since", JsonPrimitive(1))
                reason?.let { put("reason", JsonPrimitive(it)) }
            },
        ),
    )

    @Test fun pills() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            ComposerHost(TetherSkin.StudioDark) {
                Column(
                    Modifier.fillMaxWidth().background(LocalTetherTokens.current.mineral).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(session("running"), session("failed", reason = "outcome_unknown")).forEach {
                        val (label, tone) = sessionStatusPill(it, listLive = true, now = now)
                        TetherStatusPill(label, tone)
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onNodeWithTag(ComposerTag).captureRoboImage(
            "src/test/screenshots/pill-state-looks/studio-dark-phone.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }
}
