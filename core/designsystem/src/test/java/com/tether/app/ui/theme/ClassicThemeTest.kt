package com.tether.app.ui.theme

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.tether.app.ui.components.dialogScrim
import com.tether.app.ui.components.sheetScrim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSensor
import org.robolectric.util.ReflectionHelpers

/** ta-hcps: what [TetherTheme] hands out in each [VisualStyle], and what stops running in classic. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-420dpi")
class ClassicThemeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var style by mutableStateOf(VisualStyle.LiquidGlass)

    private data class Seen(
        val tokens: TetherTokens,
        val style: VisualStyle,
        val primary: Color,
        val background: Color,
        val type: TetherTypography,
        val remembered: Any,
    )

    private lateinit var seen: Seen

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit = {}) {
        rule.setContent {
            TetherTheme(ThemeMode.Light, style) {
                seen = Seen(
                    LocalTetherTokens.current,
                    LocalVisualStyle.current,
                    MaterialTheme.colorScheme.primary,
                    MaterialTheme.colorScheme.background,
                    LocalTetherTypography.current,
                    remember { Any() },
                )
                content()
            }
        }
    }

    private fun flip(to: VisualStyle) {
        rule.runOnIdle { style = to }
        rule.waitForIdle()
    }

    private fun windowColor() = (rule.activity.window.decorView.background as? ColorDrawable)?.color

    @Test
    fun theStyleFlipsAtOnceWithoutRebuildingTheContent() {
        show()
        rule.waitForIdle()
        val glass = seen
        val glassWindow = rule.activity.window.decorView.background
        assertEquals(VisualStyle.LiquidGlass, glass.style)
        assertEquals(GeneratedTokens.Studio, glass.tokens.css)

        flip(VisualStyle.Classic)
        assertEquals(VisualStyle.Classic, seen.style)
        assertEquals(VisualStyle.Classic, seen.tokens.style)
        assertEquals(GeneratedTokens.StudioClassic, seen.tokens.css)
        assertEquals("Material follows", Color(0xFF075985), GeneratedTokens.StudioClassic.violetStrong)
        assertEquals(Color(0xFF075985), seen.primary)
        assertEquals(Color(0xFFEEF1F5), seen.background)
        assertEquals("classic window canvas", 0xFFEEF1F5.toInt(), windowColor())
        assertSame("content state survives the flip", glass.remembered, seen.remembered)
        assertEquals("fonts and sizes do not change", glass.type, seen.type)

        flip(VisualStyle.LiquidGlass)
        assertEquals(GeneratedTokens.Studio, seen.tokens.css)
        assertSame("the theme XML's window background is back", glassWindow, rule.activity.window.decorView.background)
        assertNotEquals(0xFFEEF1F5.toInt(), windowColor())
    }

    @Test
    fun theLiquidGlassLookIsTodays() {
        for (skin in TetherSkin.entries) {
            val t = tokensFor(skin)
            assertSame(t, tokensFor(skin, VisualStyle.LiquidGlass))
            assertEquals(skin.tokens, t.css)
            assertEquals(skin.systemBarColor, t.barColor)
            assertEquals(skin.tokens.toggleOnBg, t.switchOn)
            assertEquals(com.tether.app.ui.components.StudioDialog.scrim, dialogScrim(t))
        }
    }

    private val light = tokensFor(TetherSkin.Studio, VisualStyle.Classic)
    private val dark = tokensFor(TetherSkin.StudioDark, VisualStyle.Classic)

    /** CLASSIC_THEME_COLORS (lib/theme-mode.ts). */
    @Test
    fun classicBarsAreTheWebsThemeColours() {
        assertEquals(Color(0xFFFFFFFF), light.barColor)
        assertEquals(Color(0xFF11141B), dark.barColor)
    }

    /** studio.css `.settings-switch[data-on]`: --violet-strong. */
    @Test
    fun aClassicSwitchThatIsOnIsVioletStrong() {
        assertEquals(Color(0xFF075985), light.switchOn)
        assertEquals(Color(0xFF7DD3FC), dark.switchOn)
    }

    /** The dialog family keeps studio.css:804's literal in both skins; every other sheet takes `--scrim` (contact at .42 light, .68 dark). */
    @Test
    fun classicScrimsAreTheWebs() {
        for (t in listOf(light, dark)) assertEquals(Color(16, 25, 44).copy(alpha = 0.34f), dialogScrim(t))
        assertEquals(Color(0x0F, 0x17, 0x2A, 107).toArgb(), sheetScrim(light).toArgb())
        assertEquals(Color(0x0A, 0x0C, 0x10, 173).toArgb(), sheetScrim(dark).toArgb())
        assertEquals(dialogScrim(tokensFor(TetherSkin.Studio)), sheetScrim(tokensFor(TetherSkin.Studio)))
    }

    @Test
    fun aScopedSetStaysClassic() {
        val scoped = TokenScope("test") { it.copy(ink = Color.Red) }.applyTo(tokensFor(TetherSkin.Studio, VisualStyle.Classic))
        assertEquals(VisualStyle.Classic, scoped.style)
        assertEquals(Color(0xFFFFFFFF), scoped.barColor)
    }

    /** The glass surface paints over the red box; in classic it draws nothing at all. */
    @Test
    fun theGlassSurfaceDrawsNothingInClassic() {
        show {
            Box(Modifier.size(80.dp).testTag("surface").background(Color.Red).liquidGlassSurface(RectangleShape, elevated = true))
        }
        fun centre() = rule.onNodeWithTag("surface").captureToImage().toPixelMap().let { it[it.width / 2, it.height / 2] }
        assertNotEquals(Color.Red, centre())
        flip(VisualStyle.Classic)
        assertEquals(Color.Red, centre())
    }

    /** Both are skipped under Robolectric, so these two pretend to be a device. */
    private fun asADevice() = ReflectionHelpers.setStaticField(Build::class.java, "FINGERPRINT", "device")

    @Test
    fun noLensIsRegisteredInClassic() {
        asADevice()
        val registry = LiquidGlassLensRegistry()
        show {
            ProvideLiquidGlassLensRegistry(registry) {
                Box(Modifier.size(80.dp).liquidGlassSurface(RectangleShape, refractBackdrop = true))
                Box(Modifier.size(40.dp).registerLiquidGlassLens(RectangleShape))
            }
        }
        rule.waitForIdle()
        assertEquals(2, registry.snapshot().size)
        flip(VisualStyle.Classic)
        assertEquals(0, registry.snapshot().size)
    }

    @Test
    fun theTiltSensorIsNotRegisteredInClassic() {
        asADevice()
        val sensors = ApplicationProvider.getApplicationContext<Context>().getSystemService(Context.SENSOR_SERVICE) as SensorManager
        shadowOf(sensors).addSensor(ShadowSensor.newInstance(Sensor.TYPE_GRAVITY))
        show()
        rule.waitForIdle()
        assertTrue("glass listens", shadowOf(sensors).listeners.isNotEmpty())
        flip(VisualStyle.Classic)
        assertTrue("classic does not", shadowOf(sensors).listeners.isEmpty())
    }
}
