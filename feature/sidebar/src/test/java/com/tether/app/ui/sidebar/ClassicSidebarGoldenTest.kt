package com.tether.app.ui.sidebar

import androidx.compose.ui.test.junit4.createComposeRule
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.VisualStyle
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-hcps: the phone's open drawer with Liquid Glass off (web v0.2.40 `data-visual-style="classic"`). */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-420dpi")
class ClassicSidebarGoldenTest(private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun classicDrawer() {
        var seen: VisualStyle? = null
        rule.snapContent(skin, "classic-drawer", "phone") {
            SidebarUnderTest(
                skin, sidebarState(SidebarShot.Drawer), TetherLayoutClass.Phone, sidebarSeed(SidebarShot.Drawer), SidebarActions(onCollapse = {}),
                style = VisualStyle.Classic, probe = { seen = LocalTetherTokens.current.style },
            )
        }
        assertEquals(VisualStyle.Classic, seen)
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}
