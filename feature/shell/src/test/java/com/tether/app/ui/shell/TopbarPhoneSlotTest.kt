package com.tether.app.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.ThemeMode
import org.junit.Assert.assertTrue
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

    private fun show(wide: Boolean, slot: Boolean, link: LinkReadout = LinkReadout.Connected) {
        rule.setContent {
            TetherTheme(ThemeMode.Light) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    val actions = TopbarActions(onOpenDrawer = {}, onOpenFiles = {}, onOpenLog = {}, onLogout = {}, onOpenSettings = {}, onNavigate = {})
                    val state = TopbarState(current = TopBarDestination.Usage, link = link, wide = wide, drawerKey = false, viewportWidth = if (wide) 1280 else 412)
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

    /** topbar.tsx:410 + topbar.module.css:551-559: a healthy link is hidden while the phone bar carries a slot; a problem shows it. */
    @Test fun theHealthyLinkPillYieldsToTheSlotOnThePhone() {
        show(wide = false, slot = true)
        rule.onAllNodesWithTag(ShellTags.ConnectionReadout).assertCountEquals(0)
    }

    /** ta-la6c (topbar.tsx:410 + css:551-559): the hidden healthy link stays a status node with the web's text; a problem shows the pill instead. */
    @Test fun theHiddenHealthyLinkStaysAStatusWithTheWebsText() {
        show(wide = false, slot = true)
        rule.onNodeWithTag(ShellTags.ConnectionStatusHidden)
            .assertContentDescriptionEquals("Secure link")
            .assertIsNotDisplayed()
    }

    @Test fun noHiddenStatusWhileThePillIsShown() {
        show(wide = false, slot = false)
        rule.onAllNodesWithTag(ShellTags.ConnectionStatusHidden).assertCountEquals(0)
    }

    /** ta-bah1 (topbar.tsx:383): the slot sits right after the brand, with the open space after it, not against the Settings cog. */
    @Test fun theSlotSitsRightAfterTheBrand() {
        show(wide = false, slot = true)
        val brand = rule.onNodeWithTag(ShellTags.Brand).fetchSemanticsNode().boundsInRoot
        val slot = rule.onNodeWithTag(ShellTags.PhoneSlot).fetchSemanticsNode().boundsInRoot
        val cog = rule.onNodeWithTag(ShellTags.SettingsKey).fetchSemanticsNode().boundsInRoot
        assertTrue("slot ${slot.left} follows brand ${brand.right}", slot.left >= brand.right - 0.5f)
        assertTrue("gap to the cog ${cog.left - slot.right} exceeds the gap to the brand ${slot.left - brand.right}", cog.left - slot.right > (slot.left - brand.right) + 50f)
    }

    @Test fun theLinkPillStaysWithoutSlotOrWhenNotConnected() {
        show(wide = false, slot = false)
        rule.onNodeWithTag(ShellTags.ConnectionReadout).assertExists()
    }

    @Test fun aLinkProblemShowsThePillBesideTheSlot() {
        show(wide = false, slot = true, link = LinkReadout.Reconnecting)
        rule.onNodeWithTag(ShellTags.ConnectionReadout).assertExists()
    }
}
