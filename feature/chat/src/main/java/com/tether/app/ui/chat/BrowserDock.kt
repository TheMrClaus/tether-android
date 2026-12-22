package com.tether.app.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import com.tether.app.client.BrowserChannel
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

/**
 * ta-ncrz, use-browser.ts :176-217 (one mount): the open pane's flag, its Full screen and its channel live above the shell switch
 * (MainShell), so crossing the expanded breakpoint (a tablet's rotation) swaps the shell without closing the socket or leaving Full
 * screen. The host asks [channelFor]; the channel is [release]d only when the pane really closes or the session changes, never when
 * a shell's composition goes away. No provider (a bare pane, the shell previews) = each host owns its own channel as before.
 */
/** ta-i9c3: what the pane itself holds (the typed address, Fit and the size it asked for), kept beside its channel. */
@Stable
class BrowserPaneDraft(url: String = "") {
    var url by mutableStateOf(url)
    var fitMode by mutableStateOf(false)
    internal val fitRequest = FitRequestRef()
    /** The viewport the pane last judged Fit against, so a rebuilt pane does not judge the same one again. */
    internal var seenViewport: Triple<Int, Int, Boolean>? = null
}

@Stable
class BrowserPaneSession {
    val control = BrowserPaneControl()
    val fullscreen = BrowserFullscreen()
    private var held: BrowserChannel? = null
    private var heldOpener: BrowserSocketOpener? = null
    /** The held channel's pane state; [release] starts a fresh one. */
    var draft = BrowserPaneDraft()
        private set
    internal var heldSessionId: String? = null
        private set

    /** The one channel for ([opener], [sessionId]); another session or opener replaces (and disposes) the old one. */
    fun channelFor(opener: BrowserSocketOpener, sessionId: String): BrowserChannel {
        held?.let { if (heldOpener === opener && heldSessionId == sessionId) return it }
        release()
        return BrowserChannel(opener, sessionId).also { held = it; heldOpener = opener; heldSessionId = sessionId }
    }

    /** The pane closed (or left its session): dispose the channel and end Full screen. */
    fun release() {
        held?.dispose()
        held = null
        heldOpener = null
        heldSessionId = null
        draft = BrowserPaneDraft()
        fullscreen.maximized = false
    }
}

val LocalBrowserPaneSession = staticCompositionLocalOf<BrowserPaneSession?> { null }

/** Provides one [BrowserPaneSession] (and its flag and Full screen locals) above the shell switch; [selectedSessionId] is the session the chat shows. */
@Composable
fun ProvideBrowserPaneSession(selectedSessionId: String?, content: @Composable () -> Unit) {
    val session = remember { BrowserPaneSession() }
    LaunchedEffect(session.control.open, selectedSessionId) {
        val held = session.heldSessionId
        if (!session.control.open || (held != null && held != selectedSessionId)) session.release()
    }
    DisposableEffect(session) { onDispose { session.release() } }
    CompositionLocalProvider(
        LocalBrowserPaneSession provides session,
        LocalBrowserPaneControl provides session.control,
        LocalBrowserFullscreen provides session.fullscreen,
        content = content,
    )
}
