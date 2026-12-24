package com.tether.app.ui.draft

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.components.TetherLayoutClass
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.shell.choiceFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * AND-124 (design B1): the small phone (360x740 less its 24dp status bar), text at 1.3x, a 280dp keyboard, a turn
 * running and a 55-character source name. The sheet's foot keeps only the keys, so the Session name field stays
 * reachable and neither key is cut.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h740dp-420dpi")
class HandoverKeyboardGeometryTest {
    @get:Rule val rule = createComposeRule()

    private val sourceName = "Parser rewrite: the second pass over the sidebar module"

    private fun show(keyboard: Dp) {
        assertEquals(55, sourceName.length)
        val seed = HandoverComposerSeed(HandoverComposerShot.Running)
        val base = seed.inputs()
        val inputs = DraftSheetInputs(
            draft = base.draft.copy(handover = base.draft.handover!!.copy(sourceName = sourceName)),
            browser = base.browser, quickPicks = base.quickPicks, workspaceRoot = base.workspaceRoot, readiness = "",
            options = base.options, v151 = true, handoverInterruptOffered = true,
        )
        rule.setContent {
            val density = LocalDensity.current.density
            TetherTheme(choiceFor(TetherSkin.entries.first())) {
                CompositionLocalProvider(LocalDensity provides Density(density, 1.3f), LocalKeyboardInset provides FixedKeyboardInset(keyboard)) {
                    Box(Modifier.size(360.dp, 716.dp)) { DraftComposerFrame(inputs, DraftSheetActions(), layout = TetherLayoutClass.Phone, sheet = true) }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun whole(tag: String, bottomLimit: Dp) {
        val node = rule.onNodeWithTag(tag, useUnmergedTree = true)
        node.assertIsDisplayed()
        val drawn = node.getBoundsInRoot()
        val full = node.getUnclippedBoundsInRoot()
        assertTrue("$tag is drawn whole: $drawn of $full", drawn == full)
        assertTrue("$tag ends above the keyboard: ${drawn.bottom} > $bottomLimit", drawn.bottom <= bottomLimit)
    }

    private fun count(tag: String) = rule.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test fun theNameFieldAndBothKeysAreReachableAboveTheKeyboard() {
        show(280.dp)
        val top = 716.dp - 280.dp
        rule.onNodeWithTag(DraftComposerTags.NameField, useUnmergedTree = true).performScrollTo()
        rule.waitForIdle()
        whole(DraftComposerTags.NameField, top)
        whole(DraftComposerTags.HandoverInterrupt, top)
        whole(DraftComposerTags.HandoverCta, top)
        assertEquals(0, count(DraftComposerTags.Explainer))
    }

    @Test fun withoutTheKeyboardTheExplainerIsInTheFoot() {
        show(0.dp)
        assertEquals(1, count(DraftComposerTags.Explainer))
    }
}
