package com.tether.app.ui.office

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.tether.app.client.OverviewFeedGate
import com.tether.app.client.TetherClient
import com.tether.app.protocol.office.UrlQuery
import com.tether.app.protocol.office.officeBackHref

/**
 * L8b R10 (ov.tsx:281-304): the Office subscribes while it is composed AND the app is started (ON_START..ON_STOP, the native `document.hidden`),
 * unsubscribes on ON_STOP and on leaving; one subscription per socket (it replaces the Overview's). [search] is the route (the web's query string),
 * [onPush] pushes one history entry (the back pill).
 */
@Composable
fun OfficeHost(
    client: TetherClient,
    search: String,
    onPush: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by client.overview.collectAsStateWithLifecycle()
    val server by client.serverUrl.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val started = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val gate = remember(client) { OverviewFeedGate(client) }
    LaunchedEffect(gate, started, server) { gate.update(visible = true, started = started, subscription = OfficeFeed.subscription, server = server) }
    DisposableEffect(gate) { onDispose { gate.leave() } }

    val data = state.data?.takeIf { OfficeFeed.isOfficeSet(it.pageSize) }
    val q = remember(search) { UrlQuery(search) }
    OfficeScreen(
        harness = q.get("harness"),
        workspaceView = q.get("group") == "workspace",
        loading = data == null,
        onBack = { onPush(officeBackHref(search, null)) },
        modifier = modifier,
    )
}

/** The shell's slot for the Office view (a small host so MainShell grows by one call). */
fun officeContent(client: TetherClient, search: String, onPush: (String) -> Unit): @Composable () -> Unit = { OfficeHost(client, search, onPush) }
