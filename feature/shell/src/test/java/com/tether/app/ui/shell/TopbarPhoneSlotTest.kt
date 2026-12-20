package com.tether.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D3-39 (topbar.tsx:383, topbar.module.css:539-541): the phone bar hosts a page's slot between the brand and the actions; the wide bar does not. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class TopbarPhoneSlotTest {
    @get:Rule val rule = createComposeRule()

    private fun show(wide: Boolean, slot: Boolean) {
        rule.setContent {
            TetherTheme(ThemeMode.Light) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val actions = TopbarActions(onOpenDrawer = {}, onOpenFiles = {}, onOpenLog = {}, onLogout = {}, onOpenSettings = {}, onNavigate = {})
                    val state = TopbarState(current = TopBarDestination.Usage, link = LinkReadout.Connected, wide = wide, drawerKey = false, viewportWidth = if (wide) 1280 else 412)
                    TetherTopbar(actions, state, onToggleMenu = {}, phoneSlot = if (slot) ({ Box(Modifier.size(40.dp).testTag("slot-probe")) }) else null)
                }
            }
        }
    }

    @Test fun thePhoneBarHostsTheSlot() {
        show(wide = false, slot = true)
        rule.onNodeWithTag(ShellTags.PhoneSlot).assertExists()
        rule.onNodeWithTag("slot-probe").assertExists()
    }

    @Test fun noSlotNoWrapper() {
        show(wide = false, slot = false)
        rule.onAllNodesWithTag(ShellTags.PhoneSlot).assertCountEquals(0)
    }

    @Test fun theWideBarNeverHostsIt() {
        show(wide = true, slot = true)
        rule.onAllNodesWithTag(ShellTags.PhoneSlot).assertCountEquals(0)
    }
}
