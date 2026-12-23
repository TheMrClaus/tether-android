package com.tether.app.ui.overview

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-hcps: the phone's Overview with Liquid Glass off (web v0.2.40 `data-visual-style="classic"`). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicOverviewGoldenTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    private val zone = TimeZone.getDefault()

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun restore() = TimeZone.setDefault(zone)

    @Test fun classicOverview() {
        rule.mainClock.autoAdvance = false
        var seen: VisualStyle? = null
        rule.setContent {
            OverviewUnderTest(skin, OverviewFixtures.populated, style = VisualStyle.Classic, probe = { seen = LocalTetherTokens.current.style })
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        assertEquals(VisualStyle.Classic, seen)
        rule.onRoot().captureRoboImage("src/test/screenshots/classic-overview/${skin.id}-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}
