package com.tether.app.ui.draft

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tether.app.ui.components.FixedKeyboardInset
import com.tether.app.ui.components.LocalKeyboardInset
import com.tether.app.ui.theme.TetherTheme
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Short windows and a 1.8x font, the frame with its own defaults (the web's full form below 768 and under a keyboard,
 * launcher-frame.css:319 and :383; the card's `100dvh - 3rem`, :10): Send stays drawn whole above the keyboard.
 */
abstract class DraftShortWindowBase(private val height: Dp, private val keyboard: Dp, private val font: Float) {
    @get:Rule val rule = createComposeRule()
    private val job = Job()

    @After fun stop() = job.cancel()

    @Test fun sendStaysWholeAboveTheKeyboard() {
        RuntimeEnvironment.setFontScale(font)
        rule.setContent {
            TetherTheme {
                CompositionLocalProvider(LocalKeyboardInset provides FixedKeyboardInset(keyboard)) {
                    Box(Modifier.fillMaxSize()) { DraftComposerFrame(draftInputs(job), DraftSheetActions()) }
                }
            }
        }
        rule.waitForIdle()
        val send = rule.onNodeWithTag(DraftComposerTags.Send, useUnmergedTree = true)
        val drawn = send.getBoundsInRoot()
        assertEquals("not clipped", send.getUnclippedBoundsInRoot(), drawn)
        assertTrue("on screen, above the keyboard: $drawn", drawn.top >= 0.dp && drawn.bottom <= height - keyboard && drawn.bottom > drawn.top)
    }
}

@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w844dp-h390dp-mdpi")
class DraftShortLandscapeTest : DraftShortWindowBase(390.dp, keyboard = 0.dp, font = 1f)

@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w700dp-h500dp-mdpi")
class DraftShortSplitKeyboardTest : DraftShortWindowBase(500.dp, keyboard = 220.dp, font = 1f)

@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w700dp-h1024dp-mdpi")
class DraftLargeFontKeyboardTest : DraftShortWindowBase(1024.dp, keyboard = 320.dp, font = 1.8f)

@RunWith(RobolectricTestRunner::class) @Config(qualifiers = "w1280dp-h800dp-mdpi")
class DraftLargeFontWideKeyboardTest : DraftShortWindowBase(800.dp, keyboard = 320.dp, font = 1.8f)
