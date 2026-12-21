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

/**
 * browser-pane.module.css :57-66 `.panelMaximized`: Full screen on a wide window covers the whole window (position fixed, inset 0,
 * over the top bar and the workspace). The shell that owns the window provides one through [LocalBrowserFullscreen] and draws
 * [pane] last over everything while [maximized]; the pane's one movable, state-keeping block moves there from its column or overlay. No provider
 * (phones) = the pane stays where it is and Full screen only hides the system bars, unchanged.
 */
@Stable
class BrowserFullscreen {
    /** The open pane's content, one movable block, registered by its host. */
    var pane by mutableStateOf<(@androidx.compose.runtime.Composable (androidx.compose.ui.Modifier) -> Unit)?>(null)

    /** The pane's Full screen. */
    var maximized by mutableStateOf(false)
}

val LocalBrowserFullscreen = staticCompositionLocalOf<BrowserFullscreen?> { null }
