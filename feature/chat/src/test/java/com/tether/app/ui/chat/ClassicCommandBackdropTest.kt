package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.tether.app.protocol.tree.JsArr
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.tokensFor
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ta-hcps: the command output dialog's backdrop, web v0.2.40 `.command-modal-overlay`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class ClassicCommandBackdropTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theBackdropIsTheWebScrimInClassicAndUnchangedInGlass() {
        var style by mutableStateOf(VisualStyle.Classic)
        val command = BackgroundCommandView("a", "npm run a", "/w", "/w/a.log", "completed", 0, null, 1.0, false, JsArr.EMPTY)
        rule.setContent {
            TetherTheme(ThemeMode.Light, style) {
                CommandOutputDialog(command, CommandActions(null, {}, { com.tether.app.client.StopCommandResult.Sent })) {}
            }
        }
        fun corner(): Int {
            rule.waitForIdle()
            return rule.onNode(isDialog()).captureToImage().asAndroidBitmap().getPixel(1, 1)
        }
        // A translucent fill is read back through premultiplied alpha: a few levels of rounding.
        fun assertColour(want: Color, got: Int) {
            val w = want.toArgb()
            for (shift in listOf(24, 16, 8, 0)) assertEquals("want %08X got %08X".format(w, got), ((w ushr shift) and 0xFF).toFloat(), ((got ushr shift) and 0xFF).toFloat(), 3f)
        }
        assertColour(tokensFor(TetherSkin.Studio, VisualStyle.Classic).scrim, corner())
        style = VisualStyle.LiquidGlass
        assertColour(Color(16, 25, 44).copy(alpha = 0.34f), corner())
    }
}
