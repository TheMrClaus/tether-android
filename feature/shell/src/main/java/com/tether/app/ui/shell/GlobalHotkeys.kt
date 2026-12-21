package com.tether.app.ui.shell

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint

/** The console's single-key shortcuts (dashboard.tsx:1403-1445): `n`, and on Sessions `[`, `j`/`k` and `1-9`. */
sealed interface Hotkey {
    data object NewSession : Hotkey
    data object ToggleSidebar : Hotkey
    data class Step(val forward: Boolean) : Hotkey
    /** The Nth (1-9) pinned workspace. */
    data class Workspace(val digit: Int) : Hotkey
}

object GlobalHotkeys {
    /**
     * lib/global-hotkeys.ts `globalHotkeyIgnored`, the chord half: Ctrl, Meta or Alt stand aside (Shift does not, as the
     * web; its `event.key` is then upper case, so `N` is not `n`). The other halves (a key a handler took, a text field,
     * the browser pane's live page) are the focus tree's: they consume the key before it bubbles here
     * ([globalHotkeys] is a bubbling `onKeyEvent`, never the preview pass).
     */
    fun resolve(event: KeyEvent, sessionsView: Boolean): Hotkey? {
        if (event.type != KeyEventType.KeyDown) return null
        if (event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return null
        val c = typed(event)
        return when {
            c == 'n' -> Hotkey.NewSession
            !sessionsView -> null // dashboard.tsx:1417: everything below drives the session rail, which only Sessions shows
            c == '[' -> Hotkey.ToggleSidebar
            c == 'j' -> Hotkey.Step(forward = true)
            c == 'k' -> Hotkey.Step(forward = false)
            c in '1'..'9' -> Hotkey.Workspace(c - '0')
            else -> null
        }
    }

    /** The character the key types (`event.key`); a key with none falls back to its key code. */
    private fun typed(event: KeyEvent): Char {
        val code = event.utf16CodePoint
        if (code != 0) return code.toChar()
        return when (event.key) {
            Key.N -> 'n'; Key.J -> 'j'; Key.K -> 'k'; Key.LeftBracket -> '['
            Key.One -> '1'; Key.Two -> '2'; Key.Three -> '3'; Key.Four -> '4'; Key.Five -> '5'
            Key.Six -> '6'; Key.Seven -> '7'; Key.Eight -> '8'; Key.Nine -> '9'
            else -> '\u0000'
        }
    }
}

/**
 * The shortcuts on a hardware keyboard. [standAside] is read when the key arrives: true while a dialog is open
 * (`document.querySelector("dialog[open]")`), so every shortcut waits. Returns true only for a key it acted on
 * ([onHotkey] true), as the web calls `preventDefault` only then.
 */
fun Modifier.globalHotkeys(sessionsView: Boolean, standAside: () -> Boolean, onHotkey: (Hotkey) -> Boolean): Modifier =
    onKeyEvent { event ->
        if (standAside()) return@onKeyEvent false
        val hotkey = GlobalHotkeys.resolve(event, sessionsView) ?: return@onKeyEvent false
        onHotkey(hotkey)
    }

/**
 * `document.querySelector("dialog[open]")` and the Usage route (dashboard.tsx:1406): true while any overlay is up. A Compose
 * Dialog or sheet is its own window, so [windowFocused] goes false for those; the shell's in-tree overlays are the other flags.
 */
fun hotkeysStandAside(
    windowFocused: Boolean,
    usageOpen: Boolean,
    settingsOpen: Boolean,
    draftOpen: Boolean,
    globalSearchOpen: Boolean,
    deviceLogOpen: Boolean,
    workspacePickerOpen: Boolean,
    updateWindowOpen: Boolean,
    fileBrowserOpen: Boolean,
    renameOpen: Boolean,
    endConfirmOpen: Boolean,
    handoverConfirmOpen: Boolean,
): Boolean = !windowFocused || usageOpen || settingsOpen || draftOpen || globalSearchOpen || deviceLogOpen || workspacePickerOpen ||
    updateWindowOpen || fileBrowserOpen || renameOpen || endConfirmOpen || handoverConfirmOpen

/** What each hotkey does (dashboard.tsx:1411-1442); true when it acted (the web's `preventDefault`). */
fun runHotkey(
    hotkey: Hotkey,
    openDraft: () -> Unit,
    toggleSidebar: () -> Unit,
    step: (forward: Boolean) -> Boolean,
    workspace: (digit: Int) -> Boolean,
): Boolean = when (hotkey) {
    Hotkey.NewSession -> { openDraft(); true }
    Hotkey.ToggleSidebar -> { toggleSidebar(); true }
    is Hotkey.Step -> step(hotkey.forward)
    is Hotkey.Workspace -> workspace(hotkey.digit)
}
