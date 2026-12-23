package com.tether.app.ui.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.tether.app.ui.TetherViewModel
import com.tether.app.ui.prefs.UiPrefs
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ta-1rzk: the session canvas is the web's `--ti-transcript` (v0.2.40 studio.css:449/:466: light --bg-panel, dark --bg-canvas), with and
 * without a conversation; the side chat's is `--bg-panel` in both themes (globals.css:11715). Read from the drawn pixels.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class TranscriptCanvasTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    private val web = when {
        !skin.isDark -> Color(0xFFFFFFFF)
        style == VisualStyle.Classic -> Color(0xFF0A0C10)
        else -> Color(0xFF07080B)
    }

    /** The canvas pixel at the left edge, half way down the transcript's region. */
    private fun canvasOf(folded: ChatFixtures.Folded, side: Boolean = false): String {
        val session = chatSession("s1", historyId = null)
        val client = ChatTestClient().also { it.show(session, folded) }
        val vm = TetherViewModel(client)
        val prefs = UiPrefs(ApplicationProvider.getApplicationContext())
        rule.setContent {
            TetherTheme(choiceFor(skin), style) {
                val projections by client.projections.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalSideChat provides if (side) SideChatEnv("Source", "s1", 1L, null, null) else null) {
                    Box(Modifier.fillMaxSize().testTag("host")) {
                        ChatScreen(vm = vm, session = session, projection = projections[session.id], workspaceRoot = "/w", prefs = prefs, showWorkspaceHeader = false)
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(SETTLE_MS)
        rule.waitForIdle()
        return hex(rule.onNodeWithTag("host").captureToImage().asAndroidBitmap().getPixel(2, 300))
    }

    private fun hex(argb: Int) = "%08X".format(argb)

    private val conversation get() = ChatFixtures.fold(*ChatFixtures.turn("t1", "Summarize the README.", "It is short.", ChatFixtures.T_IDLE))

    @Test fun aConversationSitsOnTheTranscriptCanvas() = assertEquals(hex(web.toArgb()), canvasOf(conversation))

    @Test fun anEmptyChatSitsOnTheSameCanvas() = assertEquals(hex(web.toArgb()), canvasOf(ChatFixtures.fold()))

    @Test fun theSideChatSitsOnThePanel() = assertEquals(hex(tokensFor(skin, style).css.bgPanel.toArgb()), canvasOf(conversation, side = true))

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s -> VisualStyle.entries.map { arrayOf<Any>(s, it) } }
    }
}
