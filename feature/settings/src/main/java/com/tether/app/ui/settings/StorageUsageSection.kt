package com.tether.app.ui.settings

import com.tether.app.protocol.i18n.I18n
import com.tether.app.protocol.i18n.portugueseDatePattern
import com.tether.app.protocol.i18n.DateKind
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tether.app.client.DeviceSecuritySource
import com.tether.app.client.SecurityResult
import com.tether.app.client.StorageReport
import com.tether.app.client.StorageRoot
import com.tether.app.client.StorageText
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Words of the report (components/storage-usage-section.tsx, settings-dialog.tsx:3054-3058). */
object StorageCopy {
    val CAPTION: String get() = tr("Directories for state files and workspaces, and how much disk they and the harness account folders use. Read-only.")
    val DISK_USE: String get() = tr("Disk use")
    val MEASURING_NOTE: String get() = tr("Measuring the state folder and the account folders…")
    val FAILED: String get() = tr("Could not measure the storage.")
    val REFRESH: String get() = tr("Refresh")
    val MEASURING: String get() = tr("Measuring…")
    val OWN: String get() = tr("Tether’s own files")
    val HARNESS: String get() = tr("Harness folders")
    val NONE_FOUND: String get() = tr("None found.")
    val RECLAIM: String get() = tr("Could be reclaimed (estimate)")
    val RECLAIM_NOTE: String get() = tr("Picture trash is already included in Tether’s own files above.")
    val RETENTION: String get() = tr("Transcript retention")
    val RETENTION_OVERRIDE: String get() = tr(" · a project’s own settings may override it")
    val RETENTION_UNKNOWN: String get() = tr("Unknown: Tether cannot read this harness’s retention.")
    val STALE: String get() = tr("Stale")
}

object StorageTags {
    const val Rows = "storage-rows"
    const val Refresh = "storage-refresh"
    const val DiskUse = "storage-disk-use"
    fun root(id: String) = "storage-root:$id"
    fun group(id: String) = "storage-group:$id"

    // The groups' ids, independent of their titles.
    val GroupOwn: String get() = tr("Tether’s own files")
    val GroupHarness: String get() = tr("Harness folders")
    val GroupReclaim: String get() = tr("Could be reclaimed (estimate)")
    val GroupRetention: String get() = tr("Transcript retention")
}

/** The state of the report on screen: [load] runs on every entry to the page; a minute tick re-evaluates "stale". */
@Stable
class StorageUsageController(
    private val source: DeviceSecuritySource,
    private val origin: String?,
    private val scope: CoroutineScope,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    var report: StorageReport? by mutableStateOf(null)
        private set
    var error: String by mutableStateOf("")
        private set
    var loading: Boolean by mutableStateOf(true)
        private set
    var now: Long by mutableStateOf(clock())
        private set

    fun load() {
        val o = origin ?: return
        loading = true
        scope.launch {
            try {
                val r = source.storage(o)
                if (r.origin != null && r.origin != o) return@launch
                if (r is SecurityResult.Ok) {
                    report = r.value
                    error = ""
                } else {
                    error = StorageCopy.FAILED
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                error = StorageCopy.FAILED
            } finally {
                loading = false
                now = clock()
            }
        }
    }

    fun tick() {
        now = clock()
    }
}

/** The Storage report under Workspace root, for the server signed in to. */
@Composable
internal fun StorageUsageSection(devices: DevicesBinding, narrow: Boolean, active: Boolean = true) {
    val c = devices.controller?.takeIf { it.origin != null } ?: return
    val scope = rememberCoroutineScope()
    val controller = remember(c) { StorageUsageController(c.source, c.origin, scope, devices.now) }
    // The web mounts the report on the Server & integrations page only and measures on every entry (the page stays composed here, so `active` stands for that).
    LaunchedEffect(controller, active) {
        if (!active) return@LaunchedEffect
        controller.load()
        while (true) {
            delay(60_000)
            controller.tick()
        }
    }
    StorageUsageRows(controller.report, controller.error, controller.loading, controller::load, controller.now, narrow)
}

@Composable
private fun StorageRowText(title: String?, smalls: List<AnnotatedString>, m: Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Column(m, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (title != null) Text(title, color = t.ink, style = settingsText(type.ui, 14f, 650, lineHeight = 1.5f))
        smalls.forEach { Text(it, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f)) }
    }
}

/** `.storage-group` (11sp/700, tracking 0.06em, drawn uppercase; read in its own case), 22dp above and 4dp below. */
@Composable
internal fun StorageGroup(id: String, title: String) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Text(
        title.uppercase(java.util.Locale.ROOT),
        color = t.muted,
        style = settingsText(type.ui, 11f, 700, trackingEm = 0.06f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 22.dp, bottom = 4.dp)
            .testTag(StorageTags.group(id))
            .clearAndSetSemantics { text = AnnotatedString(title); heading() },
    )
}

private fun plain(s: String) = AnnotatedString(s)

/** A root row's figures line, with its notes. */
internal fun rootLine(root: StorageRoot): String {
    var line = tr(
        "{used} used · {disk} on disk · {files}",
        "used" to StorageText.bytes(root.apparentBytes), "disk" to StorageText.bytes(root.allocatedBytes), "files" to StorageText.files(root.fileCount),
    )
    if (root.incomplete) line = tr("Incomplete: {line}", "line" to line)
    if (root.reclaimable != null) line = tr("{line} · purged automatically", "line" to line)
    if (root.sharedWith.isNotEmpty()) line = tr("{line} · also used by {names}", "line" to line, "names" to root.sharedWith.joinToString(", "))
    return line
}

internal fun ownedTotals(used: Long, disk: Long) =
    tr("Tether’s own files: {used} used, {disk} on disk.", "used" to StorageText.bytes(used), "disk" to StorageText.bytes(disk))

internal fun foreignTotals(used: Long, disk: Long) =
    tr("Harness folders (read-only): {used} used, {disk} on disk.", "used" to StorageText.bytes(used), "disk" to StorageText.bytes(disk))

internal fun unreadTemplate() = tr("Could not read: {folders}")

internal fun staleTemplate() = tr("{stale}: measured {time}. Refresh to measure again.")

internal fun measuredLine(time: String) = tr("Measured {time}.", "time" to time)

internal fun pictureTrashLine(bytes: Long, files: Long) =
    tr("{bytes} in {files} · purged automatically", "bytes" to StorageText.bytes(bytes), "files" to StorageText.files(files))

internal fun moreUnread(more: Int) = trn(more, "; and {n} more", "; and {n} more")

internal fun unreadFolders(incomplete: Int) = trn(
    incomplete,
    "One folder could not be fully read; those figures are incomplete.",
    "{n} folders could not be fully read; those figures are incomplete.",
)

/**
 * components/storage-usage-section.tsx `rootLabel`: the server names each folder in English and its id
 * picks our words; an id the app does not know shows as sent.
 */
internal fun rootLabel(root: StorageRoot): String {
    if (root.id.startsWith("account:")) {
        val account = root.label.removePrefix("Claude account: ")
        val name = when (account) {
            "Claude Code (default)" -> tr("Claude Code (default)")
            "Host default" -> tr("Host default")
            else -> account
        }
        return tr("Claude account: {label}", "label" to name)
    }
    return when (root.id) {
        "pictures" -> tr("Pictures")
        "pictures-trash" -> tr("Picture trash")
        "journals" -> tr("Session journals")
        "session-manifests" -> tr("Session records")
        "host-code" -> tr("Frozen host code")
        "host-records" -> tr("Host records")
        "worktrees" -> tr("Isolated worktrees")
        "headless-other" -> tr("Other session files")
        "attachments" -> tr("Attachments")
        "browsers" -> tr("Browser runtime")
        "browser-profiles" -> tr("Browser profiles")
        "releases" -> tr("Release notes")
        "account-sync" -> tr("Shared plugins and skills")
        "accounts-other" -> tr("Other account files")
        "codex" -> tr("Codex home")
        "opencode" -> tr("OpenCode home")
        "reasonix" -> tr("Reasonix home")
        "pi" -> tr("Pi home")
        "state-other" -> tr("Other Tether state")
        else -> root.label
    }
}

@Composable
private fun StorageRootRow(root: StorageRoot, narrow: Boolean) {
    val type = LocalTetherTypography.current
    val first = rootLine(root)
    val smalls = buildList {
        add(plain(first))
        add(buildAnnotatedString { withStyle(SpanStyle(fontFamily = type.mono)) { append(root.path) } })
        if (root.unreadableCount > 0) {
            add(
                buildAnnotatedString {
                    appendSlots(
                        unreadTemplate(),
                        "folders" to {
                            root.unreadable.take(5).forEachIndexed { i, (path, code) ->
                                if (i > 0) append("; ")
                                withStyle(SpanStyle(fontFamily = type.mono)) { append(path) }
                                append(": ${StorageText.errno(code)}")
                            }
                            if (root.unreadableCount > 5) append(moreUnread(root.unreadableCount - 5))
                        },
                    )
                },
            )
        }
    }
    SettingsRow(kind = RowKind.Server, narrow = narrow, modifier = Modifier.testTag(StorageTags.root(root.id)), text = { m -> StorageRowText(rootLabel(root), smalls, m) })
}

/** components/storage-usage-section.tsx:45-142 `StorageUsageRows`: pure, so a golden or a test hands it a report. */
@Composable
internal fun StorageUsageRows(report: StorageReport?, error: String, loading: Boolean, onRefresh: () -> Unit, now: Long, narrow: Boolean) {
    val refresh: @Composable (Modifier) -> Unit = { m ->
        TetherKey(
            onClick = onRefresh,
            classes = KeyClasses.ButtonSecondary,
            label = if (loading) StorageCopy.MEASURING else StorageCopy.REFRESH,
            icon = TetherIcons.RefreshCw,
            iconSize = 14.dp,
            enabled = !loading,
            modifier = m.testTag(StorageTags.Refresh),
        )
    }
    Column(Modifier.fillMaxWidth().testTag(StorageTags.Rows)) {
        if (report == null) {
            SettingsRow(
                kind = RowKind.Server,
                narrow = narrow,
                modifier = Modifier.testTag(StorageTags.DiskUse).semantics { liveRegion = LiveRegionMode.Polite },
                text = { m -> StorageRowText(StorageCopy.DISK_USE, listOf(plain(error.ifEmpty { StorageCopy.MEASURING_NOTE })), m) },
                control = if (error.isNotEmpty()) refresh else null,
            )
            return@Column
        }
        val stale = StorageText.stale(report, now)
        val incomplete = report.roots.count { it.incomplete }
        val owned = report.roots.filter { it.owned && it.present && (it.fileCount > 0 || it.incomplete) }
        val foreign = report.roots.filter { !it.owned && it.present }
        val t = LocalTetherTokens.current
        val smalls = buildList {
            add(plain(ownedTotals(report.owned.apparentBytes, report.owned.allocatedBytes)))
            add(plain(foreignTotals(report.foreign.apparentBytes, report.foreign.allocatedBytes)))
            add(
                buildAnnotatedString {
                    if (stale) {
                        appendSlots(
                            staleTemplate(),
                            "stale" to { withStyle(SpanStyle(fontWeight = FontWeight(650), color = t.warning)) { append(StorageCopy.STALE) } },
                            "time" to { append(measuredAt(report.computedAt)) },
                        )
                    } else {
                        append(measuredLine(measuredAt(report.computedAt)))
                    }
                    append(" ")
                    append(tr("A file reachable twice is counted once."))
                    if (error.isNotEmpty()) append(" $error")
                },
            )
            if (incomplete > 0) add(plain(unreadFolders(incomplete)))
        }
        SettingsRow(
            kind = RowKind.Server,
            narrow = narrow,
            modifier = Modifier.testTag(StorageTags.DiskUse).semantics { liveRegion = LiveRegionMode.Polite },
            text = { m -> StorageRowText(StorageCopy.DISK_USE, smalls, m) },
            control = refresh,
        )
        StorageGroup(StorageTags.GroupOwn, StorageCopy.OWN)
        owned.forEach { StorageRootRow(it, narrow) }
        StorageGroup(StorageTags.GroupHarness, StorageCopy.HARNESS)
        if (foreign.isNotEmpty()) {
            foreign.forEach { StorageRootRow(it, narrow) }
        } else {
            SettingsRow(kind = RowKind.Server, narrow = narrow, text = { m -> StorageRowText(null, listOf(plain(StorageCopy.NONE_FOUND)), m) })
        }
        StorageGroup(StorageTags.GroupReclaim, StorageCopy.RECLAIM)
        val type = LocalTetherTypography.current
        Text(StorageCopy.RECLAIM_NOTE, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.5f), modifier = Modifier.padding(bottom = 4.dp))
        SettingsRow(
            kind = RowKind.Server,
            narrow = narrow,
            text = { m ->
                StorageRowText(tr("Picture trash"), listOf(plain(pictureTrashLine(report.pictureTrashBytes, report.pictureTrashFiles))), m)
            },
        )
        val hostText = when {
            report.hostCodeUnavailable != null -> tr("Not estimated: {unavailable}", "unavailable" to StorageText.unavailable(report.hostCodeUnavailable!!))
            report.hostCodeDirs == 0L && report.hostCodeBytes == 0L -> tr("Nothing to remove")
            else -> tr("{bytes} in {folders} · removed at the next start", "bytes" to StorageText.bytes(report.hostCodeBytes), "folders" to StorageText.folders(report.hostCodeDirs))
        }
        SettingsRow(kind = RowKind.Server, narrow = narrow, text = { m -> StorageRowText(tr("Old frozen host code"), listOf(plain(hostText)), m) })
        StorageGroup(StorageTags.GroupRetention, StorageCopy.RETENTION)
        report.retention.forEach { row ->
            SettingsRow(kind = RowKind.Server, narrow = narrow, text = { m -> StorageRowText(row.label, listOf(plain(StorageText.retention(row) + StorageCopy.RETENTION_OVERRIDE)), m) })
        }
        if (report.retentionUnknownFor.isNotEmpty()) {
            SettingsRow(
                kind = RowKind.Server,
                narrow = narrow,
                text = { m -> StorageRowText(report.retentionUnknownFor.joinToString(", "), listOf(plain(StorageCopy.RETENTION_UNKNOWN)), m) },
            )
        }
    }
}

/** `new Date(ms).toLocaleString()` analogue: the device locale's ICU skeleton `yMdjms` (en-US reads "12/18/2026, 10:00:20 AM"). */
internal fun measuredAt(ms: Long, locale: java.util.Locale = java.util.Locale.getDefault(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): String {
    val pattern = portugueseDatePattern(DateKind.NumericDateTimeSeconds) ?: runCatching { android.text.format.DateFormat.getBestDateTimePattern(locale, "yMdjms") }.getOrNull()?.takeIf { it.isNotEmpty() } ?: "M/d/yyyy, h:mm:ss a"
    return java.text.SimpleDateFormat(pattern, I18n.locale(locale)).apply { timeZone = zone }.format(java.util.Date(ms))
}
