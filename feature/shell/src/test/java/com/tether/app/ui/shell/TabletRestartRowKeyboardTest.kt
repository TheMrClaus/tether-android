package com.tether.app.ui.shell

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.helpers.RestartEngineUi
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * ta-vm9k (workspace-header.tsx:187 `aria-disabled`): a REAL keyboard Tab (input mode switched to keyboard) reaches the
 * blocked Restart row, which reads disabled; Enter and Space fire no restart, while an enabled row does fire on Enter.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h800dp-mdpi")
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class TabletRestartRowKeyboardTest {
    @get:Rule val rule = createComposeRule()

    private fun tabThenPress(key: Key, enabled: Boolean): List<String> {
        val events = mutableListOf<String>()
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.Studio)) {
                val before = remember { FocusRequester() }
                val inputMode = LocalInputModeManager.current
                Column {
                    Box(Modifier.size(20.dp).focusRequester(before).focusable().testTag("before"))
                    RestartMenuRow(RestartEngineUi.MenuRow(enabled, "Checking whether this session can restart...")) { events += "restart" }
                }
                LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); before.requestFocus() }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("before").assertIsFocused().performKeyInput { pressKey(Key.Tab) }
        rule.waitForIdle()
        rule.onNodeWithTag(ShellTags.RestartRow).assertIsFocused()
        if (!enabled) rule.onNodeWithTag(ShellTags.RestartRow).assertIsNotEnabled()
        rule.onNodeWithTag(ShellTags.RestartRow).performKeyInput { pressKey(key) }
        rule.waitForIdle()
        return events
    }

    @Test fun tabReachesAnEnabledRowAndEnterFiresTheRestart() {
        assertEquals(listOf("restart"), tabThenPress(Key.Enter, enabled = true))
    }

    @Test fun tabReachesTheBlockedRowAndEnterFiresNothing() {
        assertTrue("Enter on the blocked row fires nothing", tabThenPress(Key.Enter, enabled = false).isEmpty())
    }

    @Test fun tabReachesTheBlockedRowAndSpaceFiresNothing() {
        assertTrue("Space on the blocked row fires nothing", tabThenPress(Key.Spacebar, enabled = false).isEmpty())
    }
}
