package com.tether.app.ui.draft

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.tether.app.ui.draft.launcher.LauncherBodyTags
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/**
 * launcher-frame.css:13 `background: var(--bg-panel)`: the head, the body and the foot of the dialog are one surface in
 * every theme. The pixels lie in the free side padding, 6dp inside the sheet (mdpi: a dp is a pixel).
 */
abstract class DraftBodyColourBase {
    @get:Rule val rule = createComposeRule()
    private val job = Job()

    @After fun stop() = job.cancel()

    private fun check(skin: TetherSkin, style: VisualStyle, panel: Color) {
        var token = Color.Unspecified
        rule.setContent {
            TetherTheme(mode = skin.mode, style = style) {
                token = LocalTetherTokens.current.css.bgPanel
                Box(Modifier.fillMaxSize()) { DraftComposerFrame(draftInputs(job), DraftSheetActions()) }
            }
        }
        rule.waitForIdle()
        assertEquals("the web's --bg-panel", panel, token)
        val x = rule.onNodeWithTag(DraftComposerTags.Sheet).getBoundsInRoot().left.value.roundToInt() + 6
        val map = rule.onRoot().captureToImage().toPixelMap()
        for (tag in listOf(DraftComposerTags.Header, LauncherBodyTags.Options, DraftComposerTags.Composer)) {
            val part = rule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()
            val y = ((part.top.value + part.bottom.value) / 2).roundToInt()
            assertEquals("$tag at $x,$y", Integer.toHexString(panel.toArgb()), Integer.toHexString(map[x, y].toArgb()))
        }
    }

    @Test fun glassLight() = check(TetherSkin.Studio, VisualStyle.LiquidGlass, Color(0xFFFFFFFF))

    @Test fun glassDark() = check(TetherSkin.StudioDark, VisualStyle.LiquidGlass, Color(0xFF0E121B))

    @Test fun classicLight() = check(TetherSkin.Studio, VisualStyle.Classic, Color(0xFFFFFFFF))

    @Test fun classicDark() = check(TetherSkin.StudioDark, VisualStyle.Classic, Color(0xFF11141B))
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-mdpi")
class DraftBodyColour390Test : DraftBodyColourBase()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1024dp-h768dp-mdpi")
class DraftBodyColour1024Test : DraftBodyColourBase()
