package com.tether.app.ui.shell

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ta-5a1w, the web's single-key map (dashboard.tsx:1403-1445, lib/global-hotkeys.ts). The map and each stand-aside guard:
 * a chord, a dialog, a field, a key the focused surface consumed (the browser pane's live page), and Sessions-only keys.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class GlobalHotkeysTest {
    @get:Rule val rule = createComposeRule()

    private fun down(code: Int, meta: Int = 0) = KeyEvent(android.view.KeyEvent(0, 0, android.view.KeyEvent.ACTION_DOWN, code, 0, meta))

    @Test fun theMapIsTheWebsMap() {
        assertEquals(Hotkey.NewSession, GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_N), sessionsView = true))
        assertEquals(Hotkey.ToggleSidebar, GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_LEFT_BRACKET), sessionsView = true))
        assertEquals(Hotkey.Step(true), GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_J), sessionsView = true))
        assertEquals(Hotkey.Step(false), GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_K), sessionsView = true))
        assertEquals(Hotkey.Workspace(1), GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_1), sessionsView = true))
        assertEquals(Hotkey.Workspace(9), GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_9), sessionsView = true))
        assertNull(GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_0), sessionsView = true))
        assertNull(GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_X), sessionsView = true))
    }

    @Test fun onlyNReachesOutsideSessions() {
        assertEquals(Hotkey.NewSession, GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_N), sessionsView = false))
        for (code in listOf(android.view.KeyEvent.KEYCODE_LEFT_BRACKET, android.view.KeyEvent.KEYCODE_J, android.view.KeyEvent.KEYCODE_K, android.view.KeyEvent.KEYCODE_3)) {
            assertNull(GlobalHotkeys.resolve(down(code), sessionsView = false))
        }
    }

    @Test fun aChordStandsAside() {
        for (meta in listOf(android.view.KeyEvent.META_CTRL_ON, android.view.KeyEvent.META_META_ON, android.view.KeyEvent.META_ALT_ON)) {
            assertNull(GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_N, meta), sessionsView = true))
            assertNull(GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_J, meta), sessionsView = true))
        }
        // Shift is not a chord on the web, but its key is "N", not "n".
        assertNull(GlobalHotkeys.resolve(down(android.view.KeyEvent.KEYCODE_N, android.view.KeyEvent.META_SHIFT_ON), sessionsView = true))
    }

    @Test fun keyUpIsNotAShortcut() {
        val up = KeyEvent(android.view.KeyEvent(0, 0, android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_N, 0, 0))
        assertNull(GlobalHotkeys.resolve(up, sessionsView = true))
    }

    private val fired = mutableListOf<Hotkey>()
    private var asideNow = false

    private fun host(sessionsView: Boolean = true, content: @androidx.compose.runtime.Composable () -> Unit) {
        fired.clear()
        asideNow = false
        rule.setContent {
            Box(Modifier.size(200.dp).globalHotkeys(sessionsView, standAside = { asideNow }, onHotkey = { fired += it; true })) { content() }
        }
    }

    private fun press(tag: String, key: Key) {
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.onNodeWithTag(tag).performKeyInput { keyDown(key); keyUp(key) }
        rule.waitForIdle()
    }

    @Test fun aKeyOnAPlainFocusedControlIsTheShortcut() {
        host { Box(Modifier.size(40.dp).testTag("plain").focusable()) }
        press("plain", Key.N)
        assertEquals(listOf<Hotkey>(Hotkey.NewSession), fired)
    }

    @Test fun aKeyTypedIntoATextFieldIsNotTheShortcut() {
        val text = mutableStateOf("")
        host { BasicTextField(text.value, { text.value = it }, Modifier.size(80.dp).testTag("field")) }
        press("field", Key.N)
        press("field", Key.J)
        assertEquals(emptyList<Hotkey>(), fired)
    }

    @Test fun aSurfaceThatTakesEveryKeyKeepsThemAllTheBrowserPanesLivePage() {
        host { Box(Modifier.size(40.dp).testTag("page").onKeyEvent { true }.focusable()) }
        press("page", Key.N)
        press("page", Key.One)
        assertEquals(emptyList<Hotkey>(), fired)
    }

    @Test fun anOpenDialogStandsEveryShortcutAside() {
        host { Box(Modifier.size(40.dp).testTag("plain").focusable()) }
        asideNow = true
        press("plain", Key.N)
        press("plain", Key.J)
        assertEquals(emptyList<Hotkey>(), fired)
        asideNow = false
        press("plain", Key.J)
        assertEquals(listOf<Hotkey>(Hotkey.Step(true)), fired)
    }

    @Test fun anUnhandledKeyIsLeftUnconsumed() {
        var consumed: Boolean? = null
        fired.clear()
        rule.setContent {
            Box(Modifier.size(100.dp).onKeyEvent { false }.globalHotkeys(true, { false }, { false })) {
                Box(Modifier.size(40.dp).testTag("plain").onKeyEvent { consumed = false; false }.focusable())
            }
        }
        press("plain", Key.N)
        assertEquals(false, consumed)
    }

    @Test fun jAndFriendsAreInertOutsideSessionsButNStillOpens() {
        host(sessionsView = false) { Box(Modifier.size(40.dp).testTag("plain").focusable()) }
        press("plain", Key.J)
        press("plain", Key.LeftBracket)
        press("plain", Key.N)
        assertEquals(listOf<Hotkey>(Hotkey.NewSession), fired)
    }

    private fun aside(
        windowFocused: Boolean = true, usageOpen: Boolean = false, settingsOpen: Boolean = false, draftOpen: Boolean = false,
        globalSearchOpen: Boolean = false, deviceLogOpen: Boolean = false, workspacePickerOpen: Boolean = false, updateWindowOpen: Boolean = false,
        fileBrowserOpen: Boolean = false, renameOpen: Boolean = false, endConfirmOpen: Boolean = false, handoverConfirmOpen: Boolean = false,
    ) = hotkeysStandAside(windowFocused, usageOpen, settingsOpen, draftOpen, globalSearchOpen, deviceLogOpen, workspacePickerOpen, updateWindowOpen, fileBrowserOpen, renameOpen, endConfirmOpen, handoverConfirmOpen)

    @Test fun noOverlayMeansNoStandAside() {
        assertEquals(false, aside())
    }

    @Test fun everyOverlayOrALostWindowFocusStandsTheShortcutsAside() {
        assertEquals(true, aside(windowFocused = false)) // a Compose Dialog / sheet is its own window
        assertEquals(true, aside(usageOpen = true))
        assertEquals(true, aside(settingsOpen = true))
        assertEquals(true, aside(draftOpen = true))
        assertEquals(true, aside(globalSearchOpen = true))
        assertEquals(true, aside(deviceLogOpen = true))
        assertEquals(true, aside(workspacePickerOpen = true))
        assertEquals(true, aside(updateWindowOpen = true))
        assertEquals(true, aside(fileBrowserOpen = true))
        assertEquals(true, aside(renameOpen = true))
        assertEquals(true, aside(endConfirmOpen = true))
        assertEquals(true, aside(handoverConfirmOpen = true))
    }

    @Test fun eachHotkeyReachesItsActionAndConsumesOnlyWhenItActed() {
        val log = mutableListOf<String>()
        fun run(h: Hotkey, stepActs: Boolean = true, wsActs: Boolean = true) = runHotkey(
            h,
            openDraft = { log += "draft" },
            toggleSidebar = { log += "fold" },
            step = { log += "step:$it"; stepActs },
            workspace = { log += "ws:$it"; wsActs },
        )
        assertEquals(true, run(Hotkey.NewSession))
        assertEquals(true, run(Hotkey.ToggleSidebar))
        assertEquals(true, run(Hotkey.Step(true)))
        assertEquals(false, run(Hotkey.Step(false), stepActs = false)) // no live row: the key is left alone
        assertEquals(true, run(Hotkey.Workspace(3)))
        assertEquals(false, run(Hotkey.Workspace(9), wsActs = false)) // no 9th pinned workspace
        assertEquals(listOf("draft", "fold", "step:true", "step:false", "ws:3", "ws:9"), log)
    }
}
