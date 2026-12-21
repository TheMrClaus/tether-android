package com.tether.app.ui.shell

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The tablet header's cluster ends the way the web's does (workspace-header.tsx:168-171, P3B-1): ... the dial, then Pin,
 * and the "Session links" key LAST, at the right edge (the popover's anchor). The gauge-before-dial order of the web is the
 * pre-existing N1 note, not pinned here.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
class TabletHeaderClusterOrderTest {
    @get:Rule val rule = createComposeRule()

    @Test fun pinSitsBeforeTheSessionLinksKeyWhichIsTheLastKeyOnTheBar() {
        rule.setContent { ExpandedShellUnderTest(TetherSkin.Studio, PhoneShellState(), ExpandedFixtures.idle) }
        rule.waitForIdle()
        fun b(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val pin = b(ShellTags.PinKey)
        val links = b(ShellTags.LinksKey)
        val dial = b(ShellTags.Dial)
        assertTrue("Pin ($pin) ends before the links key ($links) starts", pin.right <= links.left + 0.5f)
        assertTrue("the dial ($dial) is before Pin ($pin)", dial.right <= pin.left + 0.5f)
        assertTrue("the links key is the cluster's last: $links", links.right >= maxOf(pin.right, dial.right))
    }
}
