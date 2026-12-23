package com.tether.app.ui.office

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.mode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-hcps: the Office rooms on a phone (studio light) with Liquid Glass off (web v0.2.40 `data-visual-style="classic"`). */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicOfficeGoldenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun classicOffice() {
        val skin = TetherSkin.Studio
        val art = OfficeFixture.art(ApplicationProvider.getApplicationContext())
        val scene = OfficeSceneModel().build(OfficeFixture.input(OfficeFixture.whole, "view=office", skin, OfficeFixture.whole.size, emptyList()), art.sprites.set)
        var seen: VisualStyle? = null
        rule.setContent {
            TetherTheme(skin.mode, VisualStyle.Classic) {
                seen = LocalTetherTokens.current.style
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    OfficeScreen(scene.harnessLabel, false, scene, art, false, {}, { _, _ -> }, {})
                }
            }
        }
        rule.waitForIdle()
        assertEquals(VisualStyle.Classic, seen)
        rule.onRoot().captureRoboImage("src/test/screenshots/classic-office/studio-phone.png", roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)))
    }
}
