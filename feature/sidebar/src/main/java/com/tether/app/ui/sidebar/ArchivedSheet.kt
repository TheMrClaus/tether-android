package com.tether.app.ui.sidebar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tether.app.client.Archived
import com.tether.app.client.ArchivedPage
import com.tether.app.client.ArchivedRow
import com.tether.app.client.ArchivedSource
import com.tether.app.client.ReopenOutcome
import com.tether.app.protocol.helpers.Format
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.model.AgentSession
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.TetherSheet
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// GH #350: the sidebar's "Archived" row, the chats a search matches, and the sheet (the web's archived-sessions-dialog.tsx and reopen-control.tsx).

internal object ArchivedTags {
    const val Entry = "archived-entry"
    const val Search = "archived-search"
    const val More = "archived-more"
    const val Retry = "archived-retry"
    fun row(id: String) = "archived-row:$id"
    fun reopen(id: String) = "archived-reopen:$id"
}

/** The web waits this long after a keystroke before it asks. */
internal const val ARCHIVED_SEARCH_DEBOUNCE_MS = 200L

/**
 * The chats the sidebar search (or the harness filter) lists under "Archived": a match by title, folder or id, or by the chat's
 * text ([SidebarState.archivedTextHits]), or one the list filter already kept ([matched]). Newest first.
 */
internal fun archivedSearchMatches(state: SidebarState, matched: Set<String>): List<AgentSession> {
    val querying = state.query.isNotBlank()
    if (!querying && state.harness == null) return emptyList()
    return state.archivedSessions
        .filter { state.harness == null || it.provider == state.harness }
        .filter { !querying || it.id in matched || Archived.matches(it, state.query) || it.historyId in state.archivedTextHits }
        .sortedByDescending { it.updatedAt }
}

/** The one "Archived" row and, while searching, the matching chats with Reopen under it. */
@Composable
internal fun ArchivedEntry(
    state: SidebarState,
    matched: Set<String>,
    source: ArchivedSource,
    /** The sidebar's: the list push that takes a reopened row away must not cancel its own request and navigation. */
    scope: CoroutineScope,
    onOpenSheet: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = true,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val rows = remember(state.archivedSessions, state.query, state.harness, state.archivedTextHits, matched) { archivedSearchMatches(state, matched) }
    // `.session-archived-group`: the line above, the archive icon and the chevron say this row opens something.
    Column(
        modifier
            .padding(top = t.css.spaceXs)
            .fillMaxWidth()
            .drawBehind { drawRect(t.line, Offset.Zero, Size(size.width, 1.dp.toPx())) }
            .padding(top = t.css.spaceXs),
    ) {
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = PhoneDrawer.Floor)
                .semantics(mergeDescendants = true) { }
                .clickable(role = Role.Button, onClick = onOpenSheet)
                .padding(horizontal = if (compact) 0.dp else t.css.spaceMd)
                .testTag(ArchivedTags.Entry),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (compact) {
                Box(Modifier.width(PhoneLook.Lead), contentAlignment = Alignment.Center) { SmallIcon(TetherIcons.Archive, t.muted, 18.dp) }
            } else {
                SmallIcon(TetherIcons.Archive, t.muted, 18.dp)
            }
            Spacer(Modifier.width(8.dp))
            Text(tr("Archived"), style = css(type.ui, 0.875f, 600), color = t.ink)
            Spacer(Modifier.weight(1f))
            SmallIcon(TetherIcons.ChevronRight, t.faint, 16.dp, Modifier.padding(end = if (compact) 12.dp else 0.dp).rotate(if (rtl) 180f else 0f))
        }
        if (rows.isNotEmpty()) {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                items(rows, key = { it.id }) { session ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = t.css.spaceMd)) {
                        ArchivedTitle(session, Format.relativeTimeAgo(session.updatedAt.toDouble(), state.now.toDouble()), state.workspaceRoot) { onOpen(session.id) }
                        // What the row already says about itself hides the button; the server judges the rest at the press.
                        if (session.handedOffTo.isNullOrEmpty() && Archived.barRefusal(session.provider, session.readOnly, null) == null) {
                            ReopenControl(session, source, scope, onOpen)
                        }
                        ChatDivider()
                    }
                }
            }
        }
    }
}

/** Ends one archived chat, so its reason and Reopen are not read as the next one's. */
@Composable
private fun ChatDivider() {
    val t = LocalTetherTokens.current
    Box(Modifier.fillMaxWidth().padding(top = t.css.spaceSm).height(1.dp).background(t.line))
}

/** Title, then folder and time; pressing it reads the chat. */
@Composable
private fun ArchivedTitle(session: AgentSession, time: String, workspaceRoot: String, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .semantics(mergeDescendants = true) { }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = t.css.spaceXs)
            .testTag(ArchivedTags.row(session.id)),
    ) {
        Text(session.name, style = css(type.ui, 0.8f, 600), color = t.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "${Format.compactPath(session.cwd, workspaceRoot)} · $time",
            style = css(type.ui, 0.68f, 400),
            color = t.faint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The Reopen button and, when it does not work, the reason in its place or under it. */
@Composable
private fun ReopenControl(session: AgentSession, source: ArchivedSource, scope: CoroutineScope, onOpen: (String) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    var busy by remember(session.id) { mutableStateOf(false) }
    var outcome by remember(session.id) { mutableStateOf<ReopenOutcome?>(null) }
    val refused = outcome as? ReopenOutcome.Refused
    val message = when (val o = outcome) {
        null, is ReopenOutcome.Opened -> null
        is ReopenOutcome.Refused -> Archived.reason(o.code, session.provider)
        ReopenOutcome.Restart -> tr("Restart Tether to finish updating, then try again.")
        ReopenOutcome.Lost -> tr("No answer from Tether. Check your connection and try again.")
        ReopenOutcome.Failed -> tr("Could not reopen this chat. Try again.")
    }
    if (refused == null || !Archived.isFinalRefusal(refused.code)) {
        val label = tr("Reopen {name}", "name" to session.name)
        TextButton(
            enabled = !busy,
            onClick = {
                busy = true
                outcome = null
                scope.launch {
                    val result = source.reopen(session.id)
                    busy = false
                    outcome = result
                    if (result is ReopenOutcome.Opened) onOpen(result.id)
                }
            },
            modifier = Modifier.heightIn(min = 44.dp).semantics { contentDescription = label }.testTag(ArchivedTags.reopen(session.id)),
        ) { Text(if (busy) tr("Reopening…") else tr("Reopen")) }
    }
    message?.let { Text(it, style = css(type.ui, 0.72f, 400), color = t.muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) }
    val successor = refused?.successor
    if (successor != null) {
        TextButton(onClick = { onOpen(successor) }) { Text(tr("Open the session that took over")) }
    }
}

/** What the sheet shows of the list. [failed]: null, or true for "restart Tether". */
private data class ArchivedList(val rows: List<ArchivedRow> = emptyList(), val next: String? = null, val loading: Boolean = true, val failed: Boolean? = null)

@Composable
internal fun ArchivedSheet(
    source: ArchivedSource,
    workspaceRoot: String,
    now: Long,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
    onAdopt: (AgentSession) -> Unit = {},
) {
    TetherSheet(onDismiss = onDismiss, title = tr("Archived chats"), cardWidth = 480.dp) {
        ArchivedSheetContent(source, workspaceRoot, now, onOpen = { onDismiss(); onOpen(it) }, onAdopt = onAdopt)
    }
}

/** The sheet's body, drawn in place by the tests. The server pages and judges each row. */
@Composable
internal fun ArchivedSheetContent(
    source: ArchivedSource,
    workspaceRoot: String,
    now: Long,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAdopt: (AgentSession) -> Unit = {},
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var attempt by remember { mutableIntStateOf(0) }
    var list by remember { mutableStateOf(ArchivedList()) }
    // Only the newest request may write: every new search moves the turn on.
    val turn = remember { intArrayOf(0) }

    suspend fun load(before: String?) {
        val mine = ++turn[0]
        list = if (before == null) ArchivedList() else list.copy(loading = true, failed = null)
        val page = source.page(query.trim(), before)
        if (mine != turn[0]) return
        list = when (page) {
            is ArchivedPage.Ok -> {
                val shown = if (before == null) emptyList() else list.rows
                val ids = shown.mapTo(HashSet()) { it.session.id }
                ArchivedList(shown + page.rows.filter { it.session.id !in ids }, page.next, loading = false)
            }
            is ArchivedPage.Failed -> list.copy(loading = false, failed = page.restart)
        }
    }

    LaunchedEffect(source, query, attempt) {
        if (query.isNotEmpty()) delay(ARCHIVED_SEARCH_DEBOUNCE_MS)
        load(null)
    }

    val label = tr("Search by title, folder or id")
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.7f).dp)
            .padding(horizontal = t.css.spaceSm),
        verticalArrangement = Arrangement.spacedBy(t.css.spaceXs),
    ) {
        BasicTextField(
            value = query,
            onValueChange = {
                // The rows go with the keystroke, not when the next request leaves.
                if (it != query) {
                    turn[0]++
                    list = ArchivedList()
                    query = it
                }
            },
            singleLine = true,
            textStyle = type.body.copy(color = t.ink),
            cursorBrush = SolidColor(t.violet),
            interactionSource = interaction,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = label }
                .testTag(ArchivedTags.Search),
            // The sidebar search's box (PhoneSearchBar).
            decorationBox = { field ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = PhoneDrawer.Floor)
                        .cssSurface(RoundedCornerShape(8.dp), t.mineralDeep, CssBorder(if (focused) 2.dp else 1.dp, if (focused) t.violet else t.line))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SmallIcon(TetherIcons.Search, t.faint, 15.dp)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(label, style = type.body, color = t.faint)
                        field()
                    }
                }
            },
        )
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            items(list.rows, key = { it.session.id }) { row ->
                val session = row.session
                // The row goes with the press, so a chat the session list lacks can still be read.
                val open: (String) -> Unit = { id ->
                    if (id == session.id) onAdopt(session)
                    onOpen(id)
                }
                Column(Modifier.fillMaxWidth()) {
                    ArchivedTitle(session, Format.relativeTimeAgo((session.lastMessageAt ?: session.startedAt).toDouble(), now.toDouble()), workspaceRoot) { open(session.id) }
                    if (row.reopen.ok) {
                        ReopenControl(session, source, scope, open)
                    } else {
                        Text(Archived.reason(row.reopen.code, session.provider), style = css(type.ui, 0.72f, 400), color = t.muted)
                        val successor = row.reopen.successor
                        if (successor != null) {
                            TextButton(onClick = { onOpen(successor) }) { Text(tr("Open the session that took over")) }
                        }
                    }
                    ChatDivider()
                }
            }
            item {
                Column(Modifier.fillMaxWidth()) {
                    val failed = list.failed
                    val status = when {
                        failed == true -> tr("Restart Tether to finish updating, then try again.")
                        failed == false -> tr("Could not load the archived chats.")
                        list.loading -> tr("Loading…")
                        list.rows.isEmpty() -> if (query.isBlank()) tr("No archived chats.") else tr("No archived chat matches your search.")
                        else -> null
                    }
                    status?.let { Text(it, style = type.body, color = t.muted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
                    val next = list.next
                    if (failed != null) {
                        TextButton(onClick = { attempt++ }, modifier = Modifier.testTag(ArchivedTags.Retry)) { Text(tr("Try again")) }
                    } else if (next != null) {
                        TextButton(enabled = !list.loading, onClick = { scope.launch { load(next) } }, modifier = Modifier.testTag(ArchivedTags.More)) { Text(tr("Show more")) }
                    }
                }
            }
        }
    }
}
