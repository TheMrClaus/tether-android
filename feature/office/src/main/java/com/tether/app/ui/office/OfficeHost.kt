package com.tether.app.ui.office

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.tether.app.client.OverviewFeedGate
import com.tether.app.client.TetherClient
import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.tether.app.protocol.ServerMessage
import com.tether.app.protocol.office.OfficeCatalogEntry
import com.tether.app.protocol.office.OfficeClock
import com.tether.app.protocol.office.OfficeCollator
import com.tether.app.protocol.office.encodeUriComponent
import com.tether.app.protocol.office.officeBackHref
import com.tether.app.protocol.office.officeZoomUrl
import com.tether.app.protocol.office.officeFromUrl
import com.tether.app.protocol.office.UrlQuery
import com.tether.app.protocol.office.officeClockOffset
import com.tether.app.protocol.office.officeServerNow
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.protocol.office.officeStill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/** `new Intl.Collator("en", { sensitivity: "base", numeric: true })` (office-workspaces.ts; the workspace view's order). */
fun platformOfficeCollator(): OfficeCollator {
    val c = Collator.getInstance(Locale.ENGLISH)
    c.strength = Collator.PRIMARY
    (c as? RuleBasedCollator)?.numericCollation = true
    return OfficeCollator { a, b -> c.compare(a, b) }
}

/** The 30 s tick of the elapsed labels (ov.tsx TICK_MS). */
const val OFFICE_TICK_MS = 30_000L

/** The route's query: the shell keeps the search string, an entry's href is `/?<search>`. */
fun officeSearchOf(href: String): String = href.substringAfter('?', "")

/** dashboard.tsx:241 `markOfficeWorkspace`: the route with `ws=<room key>` last (a character tap in the workspace view REPLACES the entry). */
fun officeMarkWorkspaceSearch(search: String, key: String): String {
    val q = UrlQuery(search)
    q.delete("ws")
    val rest = q.toString()
    return "$rest${if (rest.isEmpty()) "" else "&"}ws=${encodeUriComponent(key)}"
}

/**
 * L8b R10 (ov.tsx:281-304): the Office subscribes while it is composed AND the app is started (ON_START..ON_STOP, the native `document.hidden`),
 * unsubscribes on ON_STOP and on leaving; one subscription per socket (it replaces the Overview's). [search] is the route (the web's query string),
 * [onPush] pushes one history entry, [onReplace] replaces the current one (a plate tap marks `from=<room>` first, then pushes).
 * [pinnedOf] reads the SERVER's pinned workspaces from the settings frame (never the device's fallback).
 */
@Composable
fun OfficeHost(
    client: TetherClient,
    search: String,
    pinnedOf: (ServerMessage.ServerSettings?) -> List<String>,
    onReplace: (String) -> Unit,
    onPush: (String) -> Unit,
    onOpenSession: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by client.overview.collectAsStateWithLifecycle()
    val server by client.serverUrl.collectAsStateWithLifecycle()
    val providers by client.providers.collectAsStateWithLifecycle()
    val catalog by client.providerCatalog.collectAsStateWithLifecycle()
    val settings by client.serverSettings.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val started = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val gate = remember(client) { OverviewFeedGate(client) }
    LaunchedEffect(gate, started, server) { gate.update(visible = true, started = started, subscription = OfficeFeed.subscription, server = server) }
    DisposableEffect(gate) { onDispose { gate.leave() } }

    val context = LocalContext.current
    val load by produceState<OfficeArtLoad?>(null, context) { value = withContext(Dispatchers.IO) { loadOfficeArt(context) } }
    val dark = LocalTetherTokens.current.skin.isDark
    val dim = LocalTetherTokens.current.css.sceneDim.toCssHex()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(OFFICE_TICK_MS); tick++ } }

    val data = state.data?.takeIf { OfficeFeed.isOfficeSet(it.pageSize) }
    val clock = remember { arrayOfNulls<OfficeClock>(1) }
    // The drop timer's rebuild time floor (office-view.tsx:366 `t: Math.max(drop, serverNow)`): the rebuild is never before the drop it fires for.
    val dropFloor = remember { doubleArrayOf(0.0) }
    val model = remember { OfficeSceneModel() }
    val collator = remember { platformOfficeCollator() }
    val art = (load as? OfficeArtLoad.Ready)?.art
    val pinned = pinnedOf(settings)
    val still = officeHostStill(LocalReducedMotion.current, started)
    val scene = remember(data, tick, art, providers, catalog, pinned, search, dark, dim, still) {
        if (data == null || art == null) return@remember null
        val received = System.currentTimeMillis().toDouble()
        clock[0] = officeClockOffset(clock[0], data.generatedAt.toDouble(), received)
        val usable = providers.map { OfficeProvider(it.id, it.label, it.available) }
        fun labelOf(id: String) = usable.firstOrNull { it.id == id }?.label ?: id
        model.build(
            OfficeSceneInput(
                cards = data.cards.map { it.toOfficeCard() }, totalCards = data.totalCards, search = search, dark = dark, dim = dim, collator = collator, pinned = pinned,
                catalog = catalog.filter { it.available == true }.map { OfficeCatalogEntry(it.provider, it.label ?: labelOf(it.provider), it.profileId, it.order) },
                providers = usable, nowMs = officeRebuildNow(officeServerNow(received, clock[0]), dropFloor[0]), still = still,
            ),
            art.sprites.set,
        )
    }
    // The one drop timer (office-view.tsx:362-368): when a finished lead's walk-out ends, one rebuild at that time; none under still.
    OfficeDropTimer(scene?.nextDropAt, still, { officeServerNow(System.currentTimeMillis().toDouble(), clock[0]) }) { dropFloor[0] = scene?.nextDropAt ?: 0.0; tick++ }
    val q = remember(search) { UrlQuery(search) }
    OfficeScreen(
        harnessLabel = scene?.harnessLabel,
        workspaceView = q.get("group") == "workspace",
        scene = scene, art = art, artFailed = load is OfficeArtLoad.Failed,
        onBack = { scene?.let { onPush(officeSearchOf(it.backHref)) } ?: onPush(officeSearchOf(officeBackHref(search, null))) },
        onOpenHarness = { href, from -> onReplace(officeSearchOf(officeFromUrl(search, from))); onPush(officeSearchOf(href)) },
        onOpenWorkspaces = { href -> onReplace(officeSearchOf(officeFromUrl(search, "workspaces"))); onPush(officeSearchOf(href)) },
        onZoom = { zoom -> onReplace(officeSearchOf(officeZoomUrl(search, zoom))) },
        onOpenSession = onOpenSession,
        onMarkWorkspace = { key -> onReplace(officeMarkWorkspaceSearch(search, key)) },
        modifier = modifier,
        still = still,
    )
}

/** The Office is still under reduced motion and while the app is not started (the web's `document.hidden`); the host's one wiring of [officeStill]. */
internal fun officeHostStill(reducedMotion: Boolean, started: Boolean): Boolean = officeStill(reducedMotion, !started)

/** The drop rebuild's time (office-view.tsx:366): never before the drop it fires for, so the walk always sees the lead gone. */
internal fun officeRebuildNow(serverNow: Double, dropFloor: Double): Double = maxOf(serverNow, dropFloor)

/** The wait until the drop time (office-view.tsx:362-368), or null: none under still, none without a drop time; never negative. */
internal fun officeDropDelayMs(drop: Double?, still: Boolean, serverNow: Double): Long? = if (drop == null || still) null else maxOf(0.0, drop - serverNow).toLong()

/** The one drop timer: when a finished lead's walk-out ends, [onDrop] once (a rebuild at that time); a new drop time or still restarts or cancels it. */
@Composable
internal fun OfficeDropTimer(drop: Double?, still: Boolean, serverNow: () -> Double, onDrop: () -> Unit) {
    val latest = rememberUpdatedState(onDrop)
    LaunchedEffect(drop, still) {
        val wait = officeDropDelayMs(drop, still, serverNow()) ?: return@LaunchedEffect
        delay(wait)
        latest.value()
    }
}

/** The shell's slot for the Office view (a small host so MainShell grows by one call). */
fun officeContent(
    client: TetherClient, search: String, pinnedOf: (ServerMessage.ServerSettings?) -> List<String>, onReplace: (String) -> Unit, onPush: (String) -> Unit,
    onOpenSession: (String) -> Unit = {},
): @Composable () -> Unit = { OfficeHost(client, search, pinnedOf, onReplace, onPush, onOpenSession) }
