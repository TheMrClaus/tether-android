package com.tether.app.ui.draft

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.tether.app.client.HandoverDraftState
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.draft.launcher.harnessTileTag
import com.tether.app.ui.theme.TetherTheme
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A phone on its side, 844x390 between a 24dp status bar and a 24dp gesture bar: the full form, the options and the prompt
 * in one scroll (the web's `.launcher-body`), Launch pinned under them, with the keyboard down and up (200dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w844dp-h390dp-mdpi")
class DraftLandscapePhoneTest {
    @get:Rule val rule = createComposeRule()
    private val job = Job()
    private var keyboard by mutableStateOf(0.dp)
    private var text by mutableStateOf("Hello")
    private val accounts = mutableListOf<String>()
    private var launches = 0
    private var handOvers = 0

    @After fun stop() = job.cancel()

    private fun show(handover: HandoverDraftState? = null) {
        var view: View? = null
        val actions = DraftSheetActions(
            onText = { text = it },
            onSubmit = { launches++ },
            onSubmitHandover = { handOvers++ },
            onSelectAccount = { accounts += it },
        )
        rule.setContent {
            view = LocalView.current
            TetherTheme {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(keyboard)) {
                    val inputs = remember(text) { draftInputs(job, handover, v151 = true, text = text) }
                    Box(Modifier.fillMaxSize()) { DraftComposerFrame(inputs, actions) }
                }
            }
        }
        rule.waitForIdle()
        // After the first composition: Compose installs its insets listener on the view then.
        rule.runOnUiThread {
            ViewCompat.dispatchApplyWindowInsets(
                view!!,
                WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, BAR, 0, 0))
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, BAR))
                    .setVisible(WindowInsetsCompat.Type.statusBars(), true)
                    .setVisible(WindowInsetsCompat.Type.navigationBars(), true)
                    .build(),
            )
        }
        rule.waitForIdle()
        assertEquals("the bars are in", BAR.toFloat(), node(DraftComposerTags.Sheet).getBoundsInRoot().top.value, 0.5f)
    }

    private fun node(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true)

    private fun raise(height: Dp) {
        keyboard = height
        rule.waitForIdle()
    }

    /** Drawn whole, between the title bar (or the status bar) and [bottom]. */
    private fun assertWhole(tag: String, bottom: Dp) {
        val drawn = node(tag).getBoundsInRoot()
        assertEquals("$tag is not cut", node(tag).getUnclippedBoundsInRoot(), drawn)
        val top = if (keyboard > 0.dp) BAR.dp else node(DraftComposerTags.Header).getBoundsInRoot().bottom
        assertTrue("$tag on screen: $drawn between $top and $bottom", drawn.top >= top && drawn.bottom <= bottom && drawn.bottom > drawn.top)
    }

    private fun footTop() = node(DraftComposerTags.Composer).getBoundsInRoot().top

    @Test fun aHarnessChipAndLaunchAreOnScreenAndAnswer() {
        show()
        assertEquals("the whole window", 844f, node(DraftComposerTags.Sheet).getBoundsInRoot().width.value, 0.5f)
        assertWhole(harnessTileTag("codex"), footTop())
        node(harnessTileTag("codex")).performClick()
        assertEquals(1, accounts.size)
        assertWhole(DraftComposerTags.Send, (390 - BAR).dp)
        node(DraftComposerTags.Send).performClick()
        assertEquals(1, launches)
    }

    @Test fun everyOptionIsReachedWithAndWithoutTheKeyboard() {
        show()
        for (height in listOf(0.dp, 200.dp)) {
            raise(height)
            for (tag in listOf(harnessTileTag("codex"), DraftComposerTags.WorkspaceChip, DraftComposerTags.NameField)) {
                // The chip's own scroll is the sideways strip: the caption above it moves the body.
                node(if (tag == harnessTileTag("codex")) DraftComposerTags.HarnessCaption else tag).performScrollTo()
                rule.waitForIdle()
                assertWhole(tag, footTop())
            }
            assertWhole(DraftComposerTags.Send, 390.dp - maxOf(height, BAR.dp))
        }
    }

    @Test fun thePromptKeepsItsFocusItsTextAndItsPlaceUnderTheKeyboard() {
        show()
        node(DraftComposerTags.Input).performScrollTo().performClick()
        node(DraftComposerTags.Input).performTextInput(" there")
        raise(200.dp)
        node(DraftComposerTags.Input).assertIsFocused().assertTextContains("there", substring = true)
        assertWhole(DraftComposerTags.Input, footTop())
        raise(0.dp)
        node(DraftComposerTags.Input).assertIsFocused().assertTextContains("there", substring = true)
    }

    @Test fun theHandoverSheetStaysUsable() {
        show(handoverState())
        assertWhole(harnessTileTag("codex"), footTop())
        assertWhole(DraftComposerTags.HandoverCta, (390 - BAR).dp)
        node(DraftComposerTags.HandoverCta).performClick()
        assertEquals(1, handOvers)
        node(DraftComposerTags.NameField).performScrollTo().performClick()
        raise(200.dp)
        node(DraftComposerTags.NameField).assertIsFocused()
        assertWhole(DraftComposerTags.NameField, footTop())
        assertWhole(DraftComposerTags.HandoverCta, 190.dp)
    }

    private companion object {
        const val BAR = 24
    }
}
