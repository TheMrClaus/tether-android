package com.tether.app.ui.sidebar

import androidx.compose.ui.test.junit4.createComposeRule
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * W126: one phone drawer with the three looks no other golden shows: a row working in background, two failed rows (a short and a
 * long reason) and the bottom "Other folders" block holding one live session. Classic in both skins, and Studio dark.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class SidebarStateLooksScreenshotTest(private val name: String, private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    private val F = SidebarFixtures

    private fun AgentSession.shown(state: String, reason: String? = null) = copy(
        activity = JsonObject(
            buildMap {
                put("state", JsonPrimitive(state))
                put("since", JsonPrimitive(F.NOW))
                reason?.let { put("reason", JsonPrimitive(it)) }
            },
        ),
    )

    private val sessions = listOf(
        F.live("bg", "Index the fixtures", ago = 2).shown("running"),
        // No `until`: the mark never expires, whatever clock reads it.
        F.live("short", "Apply the config edits", ago = 9).shown("failed", reason = "auth"),
        F.live("long", "Review with sub-agents", ago = 30).shown("failed", reason = "outcome_unknown"),
        F.live("away", "Sketch the importer", cwd = "/elsewhere/ideas", ago = 45),
    )

    @Test fun stateLooks() {
        val state = F.state(sessions, pinned = listOf(F.APP), current = F.APP)
        rule.snapContent(skin, name, "phone") {
            SidebarUnderTest(skin, state, TetherLayoutClass.Phone, actions = SidebarActions(onCollapse = {}), style = style)
        }
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = listOf(
            arrayOf<Any>("classic-state-looks", TetherSkin.Studio, VisualStyle.Classic),
            arrayOf<Any>("classic-state-looks", TetherSkin.StudioDark, VisualStyle.Classic),
            arrayOf<Any>("sidebar-state-looks", TetherSkin.StudioDark, VisualStyle.LiquidGlass),
        )
    }
}
