package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.tether.app.client.DraftComposerState
import com.tether.app.ui.draft.DraftComposerTags
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The launcher's model panel, settings cells, prompt box and waiting strip have the web's `--r-md` corner, 8, in every look
 * (launcher-frame.css:50-54, :74-86, :159-166; launcher.css:10).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class LauncherBoxCornerTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    /** As [LauncherTileCornerTest]: on the corner's diagonal an 8dp corner leaves 1.25dp uncovered and covers 2.75dp. */
    private fun assertCorner(tag: String, inset: Int = 0) {
        val b = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val px = rule.onRoot().captureToImage().toPixelMap()
        fun at(i: Int) = px[b.left.toInt() + i, b.top.toInt() + inset + i]
        assertEquals("$tag: rounder than 6", Color.Magenta, at(2))
        assertNotEquals("$tag: not as round as 12", Color.Magenta, at(5))
    }

    @Test fun theBoxesAreEightRound() {
        rule.setContent {
            TetherTheme(skin.mode, style) {
                Column(Modifier.background(Color.Magenta).padding(12.dp).width(380.dp)) {
                    HarnessStripPlaceholder()
                    LauncherModelPanel(2, "Personal", "Opus", false, {}, null, null, {})
                    LauncherSettingsGrid(LauncherFixtures.claude(), "~/git/tether", "Local checkout", "", {}, {})
                    Box(Modifier.width(356.dp).height(120.dp)) {
                        rememberLauncherPrompt(DraftComposerState(), null, 100.dp, {}, {}, {}).chrome()
                    }
                }
            }
        }
        rule.waitForIdle()
        assertCorner(LauncherBlockTags.StripPlaceholder, inset = (4 * rule.density.density).toInt())
        assertCorner(LauncherBlockTags.ModelPanel)
        assertCorner(LauncherGridTags.Workspace)
        assertCorner(LauncherGridTags.Name)
        assertCorner(DraftComposerTags.PromptBox)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s -> VisualStyle.entries.map { arrayOf<Any>(s, it) } }
    }
}
