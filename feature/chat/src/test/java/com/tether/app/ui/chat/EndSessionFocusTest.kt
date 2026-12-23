package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** ta-pijh (dashboard.tsx:3070-3077): the End session dialog opens with Cancel focused. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class EndSessionFocusTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun cancelHasFocusOnOpenAndEnterCancelsWithoutEnding() {
        var confirms = 0
        var cancels = 0
        rule.setContent {
            ChatHost(TetherSkin.StudioDark) {
                EndSessionDialog("demo", identity = "s1", endable = true, onConfirm = { confirms++ }, onCancel = { cancels++ })
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(END_SESSION_CANCEL_TAG).assertIsFocused()
        rule.onNodeWithTag(END_SESSION_CANCEL_TAG).performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(1, cancels)
        assertEquals(0, confirms)
    }
}
