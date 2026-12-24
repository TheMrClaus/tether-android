package com.tether.app.ui.draft

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.VisualStyle
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/**
 * ta-b23n: `.draft-dialog` has one shadow at every width, full window (under 768, launcher-frame.css:319) or card: Classic `--shadow-modal`
 * (launcher-frame.css:14), Glass `--glass-fresnel-shadow` (liquid-glass.css:422-429, which outranks it).
 * One class per width; the pixels are mdpi, so a dp is a pixel.
 */
abstract class DraftDialogShadowBase {
    @get:Rule val rule = createComposeRule()
    private val job = Job()
    private lateinit var tokens: TetherTokens

    @After fun stop() = job.cancel()

    private fun show(style: VisualStyle, mode: ThemeMode = ThemeMode.Default) {
        rule.setContent {
            TetherTheme(mode = mode, style = style) {
                tokens = LocalTetherTokens.current
                Box(Modifier.fillMaxSize()) { DraftComposerFrame(draftInputs(job), DraftSheetActions()) }
            }
        }
        rule.waitForIdle()
    }

    private fun drawn() = rule.onNodeWithTag(DraftComposerTags.Sheet).fetchSemanticsNode().config[DraftSheetShadowKey]

    private fun pixels(): PixelMap = rule.onRoot().captureToImage().toPixelMap()

    @Test fun classicDrawsShadowModal() {
        show(VisualStyle.Classic)
        assertEquals(tokens.css.shadowModal, drawn())
    }

    @Test fun glassDrawsTheFresnelShadow() {
        show(VisualStyle.LiquidGlass)
        assertEquals(tokens.css.glassFresnelShadow, drawn())
    }

    /** The header bar is opaque: the 1dp `--glass-border` (liquid-glass.css:425) is painted over it, not under it. */
    @Test fun theGlassEdgeShowsBesideTheHeaderBar() {
        show(VisualStyle.LiquidGlass)
        val card = rule.onNodeWithTag(DraftComposerTags.Sheet).getBoundsInRoot()
        val map = pixels()
        val y = card.top.value.roundToInt() + 28
        val edge = map[card.left.value.roundToInt(), y]
        val inside = map[card.left.value.roundToInt() + 3, y]
        assertTrue("the web's blue edge: $edge beside $inside", edge.blue - edge.red > inside.blue - inside.red + 0.05f)
    }

    /** The list is painted, not only declared: the card's drop shadow darkens the scrim under it. */
    protected fun assertTheCardCastsItsShadow() {
        show(VisualStyle.Classic)
        val card = rule.onNodeWithTag(DraftComposerTags.Sheet).getBoundsInRoot()
        val map = pixels()
        val under = map[map.width / 2, card.bottom.value.roundToInt() + 6]
        val corner = map[2, 2]
        assertTrue("under the card $under is darker than the bare scrim $corner", under.luminance() < corner.luminance() - 0.01f)
    }

    /** Full window, the drop shadow is off it: what shows is the Glass list's inset side rim, inside the 1dp border. */
    protected fun assertTheDockedSheetPaintsTheGlassRim() {
        // In the dark: the light rim is white on the web's white body (launcher-frame.css:13), so it cannot be told apart.
        show(VisualStyle.LiquidGlass, ThemeMode.Dark)
        val map = pixels()
        val edge = map[1, map.height / 2]
        val inside = map[4, map.height / 2]
        assertTrue("the 1dp inset rim: $edge over $inside", edge.luminance() > inside.luminance())
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-mdpi")
class DraftDialogShadowPhoneTest : DraftDialogShadowBase() {
    @Test fun theDockedSheetPaintsTheGlassRim() = assertTheDockedSheetPaintsTheGlassRim()
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w639dp-h1024dp-mdpi")
class DraftDialogShadowW639Test : DraftDialogShadowBase()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w640dp-h1024dp-mdpi")
class DraftDialogShadowW640Test : DraftDialogShadowBase() {
    @Test fun theDockedSheetPaintsTheGlassRim() = assertTheDockedSheetPaintsTheGlassRim()
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w641dp-h1024dp-mdpi")
class DraftDialogShadowW641Test : DraftDialogShadowBase() {
    @Test fun theDockedSheetPaintsTheGlassRim() = assertTheDockedSheetPaintsTheGlassRim()
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w767dp-h1024dp-mdpi")
class DraftDialogShadowW767Test : DraftDialogShadowBase()

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w768dp-h1024dp-mdpi")
class DraftDialogShadowW768Test : DraftDialogShadowBase() {
    @Test fun theCardCastsItsShadow() = assertTheCardCastsItsShadow()
}
