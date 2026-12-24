package com.tether.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.tokensFor
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * liquid-glass.css:360-371: below 48rem the model key is a `--glass-recessed-bg` pill with a 1px `--glass-control-border` (`--warning` while
 * Auto is on). Classic (globals.css:11200) and the 48rem key are borderless `--graphite-raised`.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class PhoneModelKeyLookTest(private val skin: TetherSkin, private val style: VisualStyle) {
    @get:Rule val rule = createComposeRule()

    private val t: TetherTokens = tokensFor(skin, style)
    private val glass = style == VisualStyle.LiquidGlass

    private fun near(what: String, got: Color, want: Color, by: Int = 3) = assertTrue("$what: $got is not $want", steps(got, want) <= by)

    private fun check(auto: Boolean, pill: Boolean, line: Color?) {
        rule.setContent {
            TetherTheme(choiceFor(skin), style) {
                Box(Modifier.background(LocalTetherTokens.current.graphite).padding(20.dp).width(240.dp)) {
                    SessionSettingsTrigger("Opus", "claude", autoOn = auto, lock = null, hasOtherSettings = true, onOpen = {}, pill = pill)
                }
            }
        }
        rule.waitForIdle()
        val px = rule.pixels("session-settings-trigger")
        val mid = px.height / 2
        val fill = (if (glass && !pill) t.css.glassRecessedBg else t.graphiteRaised).compositeOver(t.graphite)
        near("fill", px[8, mid], fill)
        // The end of the pill is curved: its outermost pixel is a few steps short of full cover.
        near("left edge", px[0, mid], line?.compositeOver(fill) ?: fill, by = 14)
        if (glass) near("a pill: nothing drawn 8dp in on the top row", px[16, 0], t.graphite)
    }

    @Test fun atRest() = check(auto = false, pill = false, line = if (glass) t.css.glassControlBorder else null)

    @Test fun withAutoOn() = check(auto = true, pill = false, line = if (glass) t.warning else null)

    @Test fun from48remItHasNoOutline() = check(auto = true, pill = true, line = null)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} {1}")
        fun looks(): List<Array<Any>> = TetherSkin.entries.flatMap { s -> VisualStyle.entries.map { arrayOf<Any>(s, it) } }
    }
}
