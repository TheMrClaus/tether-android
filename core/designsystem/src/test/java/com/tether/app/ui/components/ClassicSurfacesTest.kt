package com.tether.app.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.tokensFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ta-hcps part B: the shared surfaces with "Liquid Glass" off (web v0.2.40), and the glass keys unchanged. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class ClassicSurfacesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val classics = TetherSkin.entries.map { tokensFor(it, VisualStyle.Classic) }
    private val glasses = TetherSkin.entries.map { tokensFor(it) }
    private val textKeys = listOf(KeyClasses.ButtonPrimary, KeyClasses.ButtonSecondary, KeyClasses.ChatSend, KeyClasses.ChatInterrupt, KeyClasses.NewSession)

    /** studio.css:336-340. */
    @Test
    fun classicKeysHaveTheFlatTenPixelCorner() {
        for (t in classics) for (k in textKeys) for (s in KeyState.entries) assertEquals("$t $k $s", 10.dp, resolveKey(t, k, s).radius)
        for (t in glasses) for (k in textKeys) for (s in KeyState.entries) assertEquals("$t $k $s", 999.dp, resolveKey(t, k, s).radius)
    }

    /** studio.css:341-346. */
    @Test
    fun classicPrimaryKeysAreTheAccent() {
        for (t in classics) for (k in listOf(KeyClasses.ButtonPrimary, KeyClasses.ChatSend, KeyClasses.NewSession)) {
            assertEquals(KeyLook(t.accent, Color.Transparent, t.accentInk, emptyList(), 10.dp, 1f), resolveKey(t, k, KeyState.Rest))
            assertEquals(KeyLook(t.accentHover, Color.Transparent, t.accentInk, emptyList(), 10.dp, 1f), resolveKey(t, k, KeyState.Pressed))
        }
        for (t in glasses) assertEquals(t.css.ctaPlatinumBg, resolveKey(t, KeyClasses.ButtonPrimary, KeyState.Rest).face)
    }

    /** studio.css:350-358, :376-377. */
    @Test
    fun classicSecondaryAndStopStayNeutral() {
        for (t in classics) {
            assertEquals(KeyLook(t.graphite, t.lineStrong, t.ink, emptyList(), 10.dp, 1f), resolveKey(t, KeyClasses.ButtonSecondary, KeyState.Rest))
            assertEquals(t.graphiteRaised, resolveKey(t, KeyClasses.ButtonSecondary, KeyState.Pressed).face)
            assertEquals(KeyLook(t.keyFace, t.lineStrong, t.ink, emptyList(), 10.dp, 1f), resolveKey(t, KeyClasses.ChatInterrupt, KeyState.Rest))
            assertEquals(t.keyFaceHover, resolveKey(t, KeyClasses.ChatInterrupt, KeyState.Pressed).face)
        }
    }

    /** No classic rule reaches a glass key. */
    @Test
    fun glassKeysNeverMatchAClassicRule() {
        for (t in glasses) for (k in textKeys) for (s in KeyState.entries) assertTrue(matchingKeyRules(t, k, s).none { it.style == VisualStyle.Classic })
    }

    private fun pixels(content: @Composable () -> Unit): Pair<IntArray, Int> {
        rule.setContent { TetherTheme(ThemeMode.Light, VisualStyle.Classic) { Box(Modifier.testTag("s")) { content() } } }
        val b = rule.onNodeWithTag("s").captureToImage().asAndroidBitmap()
        return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } to b.width
    }

    /** studio.css:796-803: graphite to the edge, no border. */
    @Test
    fun aClassicDialogIsFlatGraphiteWithNoEdge() {
        val t = classics[0]
        val (px, w) = pixels { TetherDialogSurface { Box(Modifier.size(200.dp, 100.dp)) } }
        val row = px.size / w / 2 * w
        val inside = px.toList().subList(row, row + w).filter { it == t.graphite.toArgb() }
        assertEquals(380, inside.size) // 412 - 32
    }

    /** globals.css:6910, :8416: a card has a line on every edge; the dialog family (studio.css:796) has none. */
    @Test
    fun aClassicSheetCardHasALineAndTheDialogFamilyHasNone() {
        val t = classics[0]
        val (px, w) = pixels { TetherSheetSurface(title = "Add", docked = false, cardWidth = 300.dp) { Text("x") } }
        val row = px.size / w / 2 * w
        assertEquals(2, px.toList().subList(row, row + w).count { it == t.lineStrong.toArgb() })
    }

    @Test
    fun aClassicFamilySheetHasNoLine() {
        val t = classics[0]
        val (px, w) = pixels { TetherSheetSurface(title = "Stop", docked = false, cardWidth = 300.dp, dialogFamily = true) { Text("x") } }
        val row = px.size / w / 2 * w
        assertEquals(0, px.toList().subList(row, row + w).count { it == t.lineStrong.toArgb() })
        assertTrue(px.contains(t.graphite.toArgb()))
    }
}
