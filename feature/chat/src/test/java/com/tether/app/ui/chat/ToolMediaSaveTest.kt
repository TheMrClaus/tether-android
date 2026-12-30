package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.video.LocalVideoSurfaceEnabled
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W133: a chat clip offers Download when the shell provides a saver, and only then. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class ToolMediaSaveTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val item = ToolMediaItem("video", "video/mp4", ClipFixtures.src)
    private val saved = mutableListOf<ToolMediaItem>()
    private val saver = object : ToolMediaSaver {
        override fun save(item: ToolMediaItem) {
            saved += item
        }

        @Composable
        override fun Status(item: ToolMediaItem, modifier: Modifier) = Text("status line", modifier)
    }

    private fun show(with: ToolMediaSaver?) {
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                CompositionLocalProvider(LocalToolMediaSaver provides with, LocalVideoSurfaceEnabled provides false) {
                    ToolMediaRow(listOf(item))
                }
            }
        }
    }

    @Test fun theCardsDownloadKeySavesThatClip() {
        show(saver)
        rule.onNodeWithContentDescription("Download").performClick()
        assertEquals(listOf(item), saved)
        rule.onNodeWithText("status line").assertExists()
    }

    @Test fun theViewerHasDownloadToo() {
        show(saver)
        rule.onNodeWithContentDescription("View video full size").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("Download").assertCountEquals(2)
    }

    @Test fun withoutASaverThereIsNoDownloadKey() {
        show(null)
        rule.onAllNodesWithContentDescription("Download").assertCountEquals(0)
    }

    @Test fun theSuggestedNameIsAVideoFile() {
        assertEquals("video-" + ClipFixtures.src.substringAfterLast('/').take(8) + ".mp4", item.downloadName)
    }
}
