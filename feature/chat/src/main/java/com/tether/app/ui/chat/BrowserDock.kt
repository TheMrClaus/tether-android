package com.tether.app.ui.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import com.tether.app.client.BrowserSocketOpener
import com.tether.app.client.BrowserProfilesReply
import com.tether.app.client.BrowserProfilesRequest
import com.tether.app.client.BrowserPick

/**
 * What the chat asks the shell to show as the pane's column (dashboard.tsx `is-browser-open`:
 * from 80rem the pane is a grid column beside the workspace, not an overlay).
 */
class BrowserDockRequest(
    val opener: BrowserSocketOpener,
    val sessionId: String,
    val onClose: () -> Unit,
    val onPicked: (BrowserPick, String) -> Unit,
    val browserProfiles: (suspend (BrowserProfilesRequest) -> BrowserProfilesReply)?,
)

/**
 * The shell's pane column: the shell provides one through [LocalBrowserDock] only while its window is
 * wide enough to dock (1280dp and up); the chat publishes its open pane here instead of drawing the
 * overlay. No provider (phones, narrower windows) = the overlay and the phone sheet, unchanged.
 */
@Stable
class BrowserDock {
    var request by mutableStateOf<BrowserDockRequest?>(null)
}

val LocalBrowserDock = staticCompositionLocalOf<BrowserDock?> { null }

/**
 * The in-console browser pane's open flag, hoisted so the phone shell's `⋯` menu can toggle what the swimlane's Browser
 * chip used to (owner 12-19: the chip no longer sits on the phone's band). No provider = the chat keeps its own flag.
 */
@Stable
class BrowserPaneControl {
    var open by mutableStateOf(false)
}

val LocalBrowserPaneControl = staticCompositionLocalOf<BrowserPaneControl?> { null }

/**
 * dashboard.tsx :1052, :1061 (`browserOpen`): whether the session's browser pane is open ([open]) and the way to close it ([close]).
 * The pane (BrowserPaneHost, overlay, phone sheet or docked) reports here; the shell provides one through [LocalBrowserOpenState]
 * and the side chat sheet reads it: the sheet is hidden while the pane is open, and an Ask closes the pane.
 */
@Stable
class BrowserOpenState {
    var open by mutableStateOf(false)
    var close: (() -> Unit)? = null
}

val LocalBrowserOpenState = staticCompositionLocalOf<BrowserOpenState?> { null }
