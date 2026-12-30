package com.tether.app.ui.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Share2
import com.tether.app.client.MAX_EDIT_BYTES
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.client.WorkspaceFiles
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.serverSentence
import com.tether.app.ui.components.Spinner
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.text.CopyNoticeHost
import com.tether.app.ui.text.CopyNotices
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.text.appendSafe
import com.tether.app.ui.text.codeLabel
import com.tether.app.ui.text.proseText
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.syntax
import kotlinx.coroutines.launch

/** What the row popup's native-only items do (the host owns the system pickers); null = the item is not offered. */
class FileActionHandlers(val onSave: ((WorkspaceFileEntry) -> Unit)? = null, val onShare: ((WorkspaceFileEntry) -> Unit)? = null)

/** The popup's items for an entry, in order (D3-24): Edit (text, <= 5 MiB) · Rename · Copy to… · Move to… · Save · Share · Delete. */
enum class FileAction {
    Edit, Rename, Copy, Move, Save, Share, Delete;

    val label: String get() = when (this) {
        Edit -> tr("Edit")
        Rename -> tr("Rename")
        Copy -> tr("Copy to…")
        Move -> tr("Move to…")
        Save -> tr("Save to device…")
        Share -> tr("Share…")
        Delete -> tr("Delete")
    }
}

fun fileActionsFor(entry: WorkspaceFileEntry, handlers: FileActionHandlers?): List<FileAction> = buildList {
    if (!entry.isDirectory && FileKinds.previewKind(entry) == PreviewKind.Text && entry.size <= MAX_EDIT_BYTES) add(FileAction.Edit)
    add(FileAction.Rename)
    add(FileAction.Copy)
    add(FileAction.Move)
    if (!entry.isDirectory && handlers?.onSave != null) add(FileAction.Save)
    if (!entry.isDirectory && handlers?.onShare != null) add(FileAction.Share)
    add(FileAction.Delete)
}

/** Extra test tags of the phone browser. */
object PhoneFileTags {
    const val Up = "files-up"
    const val Filter = "files-filter"
    const val FilterFrame = "files-filter-frame"
    const val Sort = "files-sort"
    const val Menu = "files-actions-menu"
    const val Copy = "files-copy-path"
    const val Download = "files-download"
    const val Edit = "files-edit"
    const val More = "files-more"
    const val Footer = "files-footer"
    const val Crumbs = "files-crumbs"
    fun item(action: FileAction) = "files-menu-item:${action.name}"
    fun sortOption(sort: FileSort) = "files-sort-option:${sort.name}"
}

/** The phone Files browser (viewport <= 767 dp): the web's one-screen-at-a-time layout, no card, no scrim (D3-18..26). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhoneFileBrowser(
    state: FileBrowserState,
    onClose: () -> Unit,
    onUpload: () -> Unit,
    handlers: FileActionHandlers?,
    env: FileFormatEnv,
    modifier: Modifier = Modifier,
) {
    val t = LocalTetherTokens.current
    var sortOpen by remember { mutableStateOf<Rect?>(null) }
    val selected = state.selected
    BackHandler(enabled = state.itemActions != null || sortOpen != null) {
        if (state.itemActions != null) state.closeItemActions() else sortOpen = null
    }
    Box(modifier.testTag(FileBrowserTags.Dialog).fillMaxSize().background(t.css.bgPanel).windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (selected == null) {
            ListScreen(state, onClose, onUpload, env) { sortOpen = it }
        } else {
            PreviewScreen(state, selected, env, handlers)
        }
        val entry = state.itemActions
        if (entry != null) {
            AnchoredMenu(state.itemAnchor, state::closeItemActions) {
                ActionsMenuContent(entry, state, handlers)
            }
        }
        if (sortOpen != null) {
            AnchoredMenu(sortOpen, { sortOpen = null }) {
                Column(Modifier.testTag(PhoneFileTags.Menu).width(IntrinsicSize.Max).widthIn(min = 208.dp).padding(4.dp)) {
                    FileSort.entries.forEach { option ->
                        Box(Modifier.testTag(PhoneFileTags.sortOption(option))) {
                            FbMenuItem(
                                option.label, null, { state.selectSort(option); sortOpen = null },
                                trailing = if (state.sort == option) TetherIcons.Check else null,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Rule(color: Color) = Box(Modifier.fillMaxWidth().height(1.dp).background(color))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ListScreen(state: FileBrowserState, onClose: () -> Unit, onUpload: () -> Unit, env: FileFormatEnv, openSort: (Rect) -> Unit) {
    val t = LocalTetherTokens.current
    val listing = state.listing
    val ready = listing != null
    Column(Modifier.fillMaxSize().testTag(FileBrowserTags.ListPane).semantics { contentDescription = tr("Files and folders") }) {
        // Title band (D3-18).
        Box(Modifier.fillMaxWidth().background(t.css.bgPanel)) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 76.dp)) {
                Text(tr("Workspace files"), color = t.css.inkStrong, style = fbText(20f, 700, 1.2f, -0.02f), modifier = Modifier.semantics { heading() })
                val folder = FileListView.folderName(listing?.current ?: state.cwd)
                Text(
                    codeLabel(FilesPhrases.folderItems(folder, listing?.entries?.size ?: 0)),
                    color = t.css.inkMuted,
                    style = fbText(12f, 400, 1.4f, mono = true),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            FbIconKey(TetherIcons.X, tr("Close file browser"), onClose, Modifier.align(Alignment.CenterEnd).padding(end = 16.dp))
            Box(Modifier.align(Alignment.BottomStart)) { Rule(t.css.border) }
        }
        // Path band (D3-19).
        Column(Modifier.fillMaxWidth().background(t.css.bgRail)) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { PathBox(state) }
            Rule(t.css.border)
        }
        // Filter + sort band (D3-20).
        Column(Modifier.fillMaxWidth().background(t.css.bgPanel)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterField(state, ready, Modifier.weight(1f))
                SortKey(state, openSort)
            }
            Rule(t.css.border)
        }
        // Action band (D3-21).
        Column(Modifier.fillMaxWidth().background(t.css.bgRail)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FbButton(tr("Folder"), { state.openNamePrompt(NamePromptMode.NewFolder) }, Modifier.weight(1f), TetherIcons.FolderPlus, enabled = ready, contentDescription = tr("New folder"))
                FbButton(tr("File"), { state.openNamePrompt(NamePromptMode.NewFile) }, Modifier.weight(1f), TetherIcons.FilePlus, enabled = ready, contentDescription = tr("New file"))
                val uploading = state.uploading != null
                FbButton(
                    if (uploading) tr("Uploading…") else tr("Upload"), onUpload, Modifier.weight(1f).testTag(FileBrowserTags.Uploading.takeIf { uploading } ?: "files-upload"),
                    TetherIcons.Upload, enabled = ready && !uploading, primary = true, spinner = uploading,
                    contentDescription = if (uploading) tr("Uploading files") else tr("Upload files"),
                )
            }
            Rule(t.css.border)
        }
        if (state.mutationError.isNotEmpty()) {
            FbBanner(proseText(serverSentence(state.mutationError)), danger = true, modifier = Modifier.testTag(FileBrowserTags.MutationBanner))
        } else if (state.notice != null) {
            val notice = state.notice!!
            val tokens = com.tether.app.ui.text.tokenStyle(t)
            val line = remember(notice, tokens) {
                androidx.compose.ui.text.buildAnnotatedString {
                    append(notice.before)
                    appendSafe(notice.name, SafeText.Rule.Line, tokens)
                    append(notice.after)
                }
            }
            FbBanner(line, danger = false, modifier = Modifier.testTag(FileBrowserTags.MutationBanner))
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            val visible = state.visibleEntries
            when {
                state.loading -> PhoneState(null, null, tr("Reading workspace…"), spinner = true)
                state.error.isNotEmpty() -> PhoneState(TetherIcons.FolderOpen, null, state.error, alert = true) {
                    FbButton(tr("Try again"), state::retry)
                }
                listing != null && listing.entries.isEmpty() -> PhoneState(TetherIcons.FolderOpen, null, tr("No visible files or folders here."))
                listing != null && visible.isEmpty() -> PhoneState(TetherIcons.FolderOpen, null, tr("No items match “{filter}”.", "filter" to state.filter.trim())) {
                    FbButton(tr("Clear filter"), state::clearFilter)
                }
                listing != null -> LazyColumn(Modifier.fillMaxSize()) {
                    items(visible, key = { it.path }) { entry -> PhoneRow(entry, state, env) }
                }
            }
        }
        ListFooter(listing?.current ?: state.cwd, listing?.entries.orEmpty())
    }
}

/** `.file-browser-list-footer` on the phone (globals.css 2858-2878, 3090): 32 dp, the path cut at its start, "N folders · N files". */
@Composable
private fun ListFooter(directory: String, entries: List<WorkspaceFileEntry>) {
    val t = LocalTetherTokens.current
    val style = fbText(12f, 400, mono = true).copy(color = t.css.inkMuted)
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    Column(Modifier.fillMaxWidth().background(t.css.bgPanel).testTag(FileBrowserTags.ListFooter)) {
        Rule(t.css.border)
        Row(
            Modifier.fillMaxWidth().height(31.dp).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
                val maxPx = constraints.maxWidth
                val shown = remember(directory, maxPx, style) {
                    FileListView.startEllipsis(directory) { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= maxPx }
                }
                Text(codeLabel(shown), style = style, maxLines = 1, softWrap = false, modifier = Modifier.testTag(FileBrowserTags.ListFooterPath))
            }
            Text(FileListView.footerCounts(entries), style = style, maxLines = 1, softWrap = false, modifier = Modifier.testTag(FileBrowserTags.ListFooterCounts))
        }
    }
}

/** `.file-browser-path`: Up + the (collapsed) crumbs in one 44 dp box. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PathBox(state: FileBrowserState) {
    val t = LocalTetherTokens.current
    val listing = state.listing
    val shape = RoundedCornerShape(t.css.rSm)
    Row(
        Modifier
            .testTag(FileBrowserTags.Breadcrumbs)
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .height(IntrinsicSize.Min)
            .clip(shape)
            .border(1.dp, t.css.border, shape)
            .semantics { contentDescription = tr("Workspace path") },
    ) {
        val upEnabled = listing?.parent != null && !state.loading
        val upInteraction = remember { MutableInteractionSource() }
        val upPressed by upInteraction.collectIsPressedAsState()
        val upInk = if (upEnabled) t.css.inkStrong else t.css.inkFaint
        Row(
            Modifier
                .testTag(PhoneFileTags.Up)
                .fillMaxHeight()
                .background(if (upPressed && upEnabled) t.css.bgSubtle else t.css.bgRaised)
                .semantics { contentDescription = tr("Up to parent folder") }
                .clickable(upInteraction, indication = null, enabled = upEnabled, role = Role.Button) { state.openParent() }
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(TetherIcons.ArrowUp, contentDescription = null, tint = upInk, modifier = Modifier.size(16.dp))
            Text(tr("Up"), color = upInk, style = fbText(13f, 600), maxLines = 1)
        }
        Box(Modifier.fillMaxHeight().width(1.dp).background(t.css.border))
        Box(Modifier.weight(1f).fillMaxHeight().background(t.css.bgCode), contentAlignment = Alignment.CenterStart) {
            if (listing == null) {
                Text(codeLabel(state.cwd), color = t.css.inkMuted, style = fbText(13f, mono = true), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp))
            } else {
                val crumbs = listing.breadcrumbs
                val collapsed = FileListView.collapses(crumbs.size, state.crumbsExpanded)
                val shown = if (collapsed) crumbs.withIndex().toList().takeLast(2) else crumbs.withIndex().toList()
                val items: @Composable () -> Unit = {
                    if (crumbs.size > 2) {
                        Crumb("…", current = false, chevron = false, description = tr("Show full path"), expanded = state.crumbsExpanded) { state.toggleCrumbs() }
                    }
                    shown.forEach { (index, crumb) ->
                        Crumb(crumb.name, current = index == crumbs.lastIndex, chevron = index > 0, description = null, expanded = null) { state.loadDirectory(crumb.path) }
                    }
                }
                if (state.crumbsExpanded) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically), itemVerticalAlignment = Alignment.CenterVertically) { items() }
                } else {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) { items() }
                }
            }
        }
    }
}

@Composable
private fun Crumb(name: String, current: Boolean, chevron: Boolean, description: String?, expanded: Boolean?, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        if (chevron) Icon(TetherIcons.ChevronRight, contentDescription = null, tint = t.css.inkFaint, modifier = Modifier.size(12.dp))
        Box(
            Modifier
                .heightIn(min = 32.dp)
                .clip(RoundedCornerShape(t.css.rXs))
                .background(if (current || pressed) t.css.bgSubtle else Color.Transparent)
                .semantics {
                    if (description != null) contentDescription = description
                    if (current) stateDescription = tr("Current folder")
                    if (expanded != null) stateDescription = if (expanded) tr("Expanded") else tr("Collapsed")
                }
                .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (description != null) name else codeLabel(name).text,
                color = if (current || pressed) t.css.inkStrong else t.css.inkMuted,
                style = fbText(13f, if (current) 600 else 400, mono = true),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FilterField(state: FileBrowserState, ready: Boolean, modifier: Modifier) {
    val t = LocalTetherTokens.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(t.css.rSm)
    val accent = t.accent
    val radius = t.css.rSm
    Row(
        modifier
            .heightIn(min = 44.dp)
            .testTag(PhoneFileTags.FilterFrame)
            .semantics { stateDescription = if (focused) "framed" else "plain" }
            .drawBehind {
                if (focused) {
                    val out = 2.dp.toPx()
                    drawRoundRect(
                        accent, Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out),
                        CornerRadius(radius.toPx() + out), style = Stroke(out),
                    )
                }
            }
            .clip(shape)
            .background(t.css.bgCode)
            .border(1.dp, t.css.borderControl, shape)
            .padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(TetherIcons.Search, contentDescription = null, tint = t.css.inkMuted, modifier = Modifier.size(16.dp))
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                value = state.filter,
                onValueChange = state::updateFilter,
                enabled = ready,
                singleLine = true,
                textStyle = fbText(16f).copy(color = t.css.inkStrong),
                cursorBrush = SolidColor(t.css.inkStrong),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Search),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(PhoneFileTags.Filter)
                    .semantics { contentDescription = tr("Filter files") }
                    .onFocusChanged { focused = it.isFocused },
            )
            if (state.filter.isEmpty()) Text(tr("Filter files…"), color = t.css.inkMuted, style = fbText(16f), maxLines = 1)
        }
    }
}

@Composable
private fun SortKey(state: FileBrowserState, openSort: (Rect) -> Unit) {
    val t = LocalTetherTokens.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(t.css.rSm)
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val chevron = t.css.inkMuted
    Box(
        Modifier
            .testTag(PhoneFileTags.Sort)
            .heightIn(min = 44.dp)
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .clip(shape)
            .background(if (pressed) t.css.bgSubtle else t.css.bgCode)
            .border(1.dp, t.css.borderControl, shape)
            .semantics { contentDescription = tr("Sort by"); stateDescription = state.sort.label }
            .clickable(interaction, indication = null, role = Role.Button) { openSort(bounds) }
            .padding(start = 10.dp, end = 24.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        // The web select is as wide as its widest option ("Modified") whatever is picked, so the key
        // and the filter beside it never shift (workspace-file-browser.tsx SortKey, globals.css 2709-2746).
        val style = fbText(13f, 500)
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val widest = remember(style, density) {
            with(density) { FileSort.entries.maxOf { measurer.measure(it.label, style).size.width }.toDp() }
        }
        Text(state.sort.label, color = t.css.inkStrong, style = style, maxLines = 1, modifier = Modifier.widthIn(min = widest))
        // The web's drawn mark (globals.css 2735-2746): a 6x6 L-stroke of 1.5 dp, rotated 45 degrees, 11 dp from the right.
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .offset(x = 12.25.dp, y = (-1.2).dp)
                .size(7.5.dp)
                .drawBehind {
                    val w = 1.5.dp.toPx()
                    rotate45(this, chevron, w)
                },
        )
    }
}

private fun rotate45(scope: androidx.compose.ui.graphics.drawscope.DrawScope, color: Color, w: Float) {
    scope.run {
        withTransform({ rotate(45f, Offset(size.width / 2, size.height / 2)) }) {
            drawLine(color, Offset(size.width - w / 2, 0f), Offset(size.width - w / 2, size.height), w)
            drawLine(color, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
        }
    }
}

@Composable
private fun PhoneRow(entry: WorkspaceFileEntry, state: FileBrowserState, env: FileFormatEnv) {
    val t = LocalTetherTokens.current
    val selected = state.selected?.path == entry.path
    val menuOpen = state.itemActions?.path == entry.path
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg = when {
        selected -> t.css.accentSoft
        menuOpen -> t.css.bgSubtle
        pressed -> t.css.bgRaised
        else -> Color.Transparent
    }
    val kind = FileListView.kindOf(entry)
    val tint = when (kind) {
        EntryKind.Folder -> t.syntax.type
        EntryKind.Text -> t.syntax.keyword
        EntryKind.Image -> t.syntax.string
        EntryKind.Video -> t.syntax.number
        EntryKind.Other -> t.css.inkMuted
    }
    val icon = when (kind) {
        EntryKind.Folder -> TetherIcons.Folder
        EntryKind.Text -> TetherIcons.FileCode2
        EntryKind.Image -> TetherIcons.FileImage
        EntryKind.Video -> TetherIcons.FileVideo2
        EntryKind.Other -> if (FileKinds.previewKind(entry) == PreviewKind.Text) TetherIcons.FileText else TetherIcons.File
    }
    var anchor by remember { mutableStateOf(Rect.Zero) }
    Column(Modifier.testTag(FileBrowserTags.row(entry.path))) {
        Row(
            Modifier.fillMaxWidth().background(bg).heightIn(min = 56.dp).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) { if (!entry.isDirectory) this.selected = selected }
                    .clickable(interaction, indication = null, role = Role.Button) { state.activate(entry) },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = if (entry.isDirectory) tr("Folder") else null, tint = tint, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        codeLabel(entry.name),
                        color = if (selected) t.accent else t.css.inkStrong,
                        style = fbText(15f, 600),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        (if (entry.isDirectory) tr("Folder") else FileFormat.size(entry.size)) + " · " + FileFormat.listModified(entry.mtime, env),
                        color = t.css.inkMuted,
                        style = fbText(12f, 400, 1.4f, mono = true),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                val shape = RoundedCornerShape(t.css.rSm)
                Box(
                    Modifier
                        .testTag(PhoneFileTags.More)
                        .size(44.dp)
                        .onGloballyPositioned { anchor = it.boundsInWindow() }
                        .clip(shape)
                        .then(if (menuOpen) Modifier.background(t.css.bgPanel).border(1.dp, t.css.border, shape) else Modifier)
                        .semantics { contentDescription = tr("Actions for {line}", "line" to SafeText.line(entry.name)) }
                        .clickable(role = Role.Button, indication = null, interactionSource = remember { MutableInteractionSource() }) { state.openItemActions(entry, anchor) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(TetherIcons.Ellipsis, contentDescription = null, tint = t.css.inkMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
        Rule(if (selected) Color.Transparent else if (menuOpen) t.css.borderStrong else t.css.border)
    }
}

/** `.file-browser-state` (list: icon ink-muted) and `.file-browser-preview-empty` (preview: icon ink-faint, h3). */
@Composable
internal fun PhoneState(
    icon: ImageVector?,
    title: String?,
    message: String,
    modifier: Modifier = Modifier,
    spinner: Boolean = false,
    alert: Boolean = false,
    preview: Boolean = false,
    iconSize: Dp = 24.dp,
    action: (@Composable () -> Unit)? = null,
) {
    val t = LocalTetherTokens.current
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 192.dp)
            .padding(24.dp)
            .semantics(mergeDescendants = true) { liveRegion = if (alert) LiveRegionMode.Assertive else LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (spinner) Spinner(22.dp, t.accent)
        else if (icon != null) Icon(icon, contentDescription = null, tint = if (preview) t.css.inkFaint else t.css.inkMuted, modifier = Modifier.size(iconSize))
        if (title != null) {
            Text(title, color = t.css.inkStrong, style = fbText(14f, 650, 1.3f), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp).semantics { heading() })
        }
        Text(proseText(serverSentence(message)), color = t.css.inkMuted, style = fbText(13f, 400, 1.55f), textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 544.dp))
        action?.invoke()
    }
}

/** `.file-browser-preview-error` (also the mutation banner): padding 8/16, top border, 12 sp / 1.4. */
@Composable
internal fun FbBanner(message: androidx.compose.ui.text.AnnotatedString, danger: Boolean, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Column(modifier.fillMaxWidth()) {
        Rule(if (danger) t.css.dangerBorder else t.css.border)
        Text(
            message,
            color = if (danger) t.danger else t.css.inkMuted,
            style = fbText(12f, 500, 1.4f),
            modifier = Modifier
                .fillMaxWidth()
                .background(if (danger) t.css.dangerBg else t.css.bgRaised)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics { liveRegion = if (danger) LiveRegionMode.Assertive else LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun ActionsMenuContent(entry: WorkspaceFileEntry, state: FileBrowserState, handlers: FileActionHandlers?) {
    val t = LocalTetherTokens.current
    Column(Modifier.testTag(PhoneFileTags.Menu).width(IntrinsicSize.Max).widthIn(min = 208.dp).padding(4.dp)) {
        Text(
            codeLabel(entry.name),
            color = t.css.inkMuted,
            style = fbText(12f, 400, 1.4f, mono = true),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
        )
        Rule(t.css.border)
        Spacer(Modifier.height(4.dp))
        val actions = fileActionsFor(entry, handlers)
        actions.forEach { action ->
            if (action == FileAction.Delete) {
                Box(Modifier.padding(vertical = 4.dp)) { Rule(t.css.border) }
            }
            Box(Modifier.testTag(PhoneFileTags.item(action))) {
                val (icon, run) = when (action) {
                    FileAction.Edit -> TetherIcons.FilePen to { state.pickAction(state::openEditorFromMenu) }
                    FileAction.Rename -> TetherIcons.Pencil to { state.pickAction { state.openNamePrompt(NamePromptMode.Rename, it) } }
                    FileAction.Copy -> TetherIcons.Copy to { state.pickAction { state.openDestPicker(it, DestinationMode.Copy) } }
                    FileAction.Move -> TetherIcons.FolderInput to { state.pickAction { state.openDestPicker(it, DestinationMode.Move) } }
                    FileAction.Save -> TetherIcons.Download to { state.pickAction { handlers?.onSave?.invoke(it) } }
                    FileAction.Share -> Lucide.Share2 to { state.pickAction { handlers?.onShare?.invoke(it) } }
                    FileAction.Delete -> TetherIcons.Trash2 to { state.pickAction(state::openDeleteConfirm) }
                }
                FbMenuItem(action.label, icon, run, danger = action == FileAction.Delete)
            }
        }
    }
}

/** Phone screen 2 (D3-26): the preview owns the whole surface. */
@Composable
private fun PreviewScreen(state: FileBrowserState, entry: WorkspaceFileEntry, env: FileFormatEnv, handlers: FileActionHandlers?) {
    val t = LocalTetherTokens.current
    val kind = FileKinds.previewKind(entry)
    val full = state.previewFullscreen
    val clipboard = LocalClipboard.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val editInfo = state.editEntry(entry)
    val canEdit = editInfo == EditEntry.Edit
    var moreAnchor by remember { mutableStateOf(Rect.Zero) }
    Column(Modifier.fillMaxSize().testTag(FileBrowserTags.Preview).background(t.css.bgPanel).semantics { contentDescription = tr("File preview") }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FbIconKey(TetherIcons.ArrowLeft, tr("Back to file list"), state::clearSelection, Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(
                    codeLabel(entry.name), color = t.css.inkStrong, style = fbText(18f, 700, 1.0f, -0.01f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() },
                )
                val lines = state.text?.let { FileListView.lineCount(it) }
                val meta = buildString {
                    append(FileListView.typeLabel(entry)).append(" · ").append(FileFormat.size(entry.size))
                    if (kind == PreviewKind.Text && lines != null) append(" · ").append(FilesPhrases.lines(lines, FileListView.grouped(lines)))
                }
                Text(meta, color = t.css.inkMuted, style = fbText(12f, 400, 1.33f, mono = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FbIconKey(
                if (full) TetherIcons.Minimize2 else TetherIcons.Maximize2,
                if (full) tr("Exit fullscreen preview") else tr("Expand preview to fullscreen"),
                state::toggleFullscreen, Modifier.padding(end = 16.dp, top = 8.dp, bottom = 8.dp), iconSize = 16.dp, selected = full,
            )
        }
        if (!full) {
            Column(Modifier.fillMaxWidth().background(t.css.bgRail)) {
                Rule(t.css.border)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FbButton(
                        if (state.copiedPath) tr("Copied") else tr("Copy path"),
                        {
                            scope.launch {
                                try {
                                    clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(android.content.ClipData.newPlainText("path", entry.path)))
                                    state.markPathCopied()
                                } catch (_: Exception) {
                                    state.reportPreviewError(tr("The path could not be copied."))
                                }
                            }
                        },
                        Modifier.testTag(PhoneFileTags.Copy),
                        if (state.copiedPath) TetherIcons.Check else TetherIcons.Copy,
                    )
                    if (!entry.isDirectory) {
                        FbButton(tr("Download"), { handlers?.onSave?.invoke(entry) }, Modifier.testTag(PhoneFileTags.Download), TetherIcons.Download, enabled = handlers?.onSave != null)
                    }
                    if (canEdit) FbButton(tr("Edit"), { state.openEditor(entry) }, Modifier.testTag(PhoneFileTags.Edit), TetherIcons.Pencil)
                    Spacer(Modifier.weight(1f))
                    FbIconKey(
                        TetherIcons.Ellipsis, tr("Actions for {line}", "line" to SafeText.line(entry.name)), { state.openItemActions(entry, moreAnchor) },
                        Modifier.testTag(PhoneFileTags.More), radius = t.css.rSm, iconSize = 16.dp, onBounds = { moreAnchor = it },
                    )
                }
                Rule(t.css.border)
            }
        }
        (editInfo as? EditEntry.ViewOnly)?.let { info ->
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).testTag(FileBrowserTags.ViewOnlyNotice).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(TetherIcons.Info, contentDescription = null, tint = t.css.inkMuted, modifier = Modifier.padding(top = 1.dp).size(14.dp))
                Text(info.notice, color = t.css.inkMuted, style = fbText(12f, 400, 1.5f))
            }
        }
        val notices = remember(entry.path) { CopyNotices() }
        val bodyBg = if (kind == PreviewKind.Video) t.css.bgCode else t.syntax.bg
        Box(Modifier.fillMaxWidth().weight(1f).background(bodyBg)) {
            PreviewBody(state, entry, kind, notices)
            CopyNoticeHost(notices, Modifier.align(Alignment.BottomCenter).padding(8.dp))
        }
        if (state.previewError.isNotEmpty()) FbBanner(proseText(serverSentence(state.previewError)), danger = true, modifier = Modifier.testTag(FileBrowserTags.PreviewError))
        if (!full) {
            Column(Modifier.testTag(PhoneFileTags.Footer).fillMaxWidth().background(t.css.bgPanel)) {
                Rule(t.css.border)
                Row(Modifier.fillMaxWidth().heightIn(min = 32.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    val note = FileListView.footerNote(kind, state.notUtf8, entry.size > MAX_EDIT_BYTES)
                    Text(note, color = t.css.inkMuted, style = fbText(12f, 400, mono = true).copy(fontFeatureSettings = "tnum"), maxLines = 1)
                    Text(FileFormat.listModified(entry.mtime, env), color = t.css.inkMuted, style = fbText(12f, 400, mono = true).copy(fontFeatureSettings = "tnum"), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun PreviewBody(state: FileBrowserState, entry: WorkspaceFileEntry, kind: PreviewKind, notices: CopyNotices) {
    val t = LocalTetherTokens.current
    when {
        kind == PreviewKind.Image -> Box(Modifier.fillMaxSize().checkerboard(t.css.bgRaised, t.css.bgCanvas).padding(16.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.border(1.dp, t.css.border, RoundedCornerShape(t.css.rXs))) { ImagePreview(state, entry) }
        }
        kind == PreviewKind.Audio -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            state.video?.let { AudioPanel(it) }
        }
        kind == PreviewKind.Video -> Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
            state.video?.let { VideoPreview(it, entry.name) }
        }
        kind == PreviewKind.Text && entry.size > WorkspaceFiles.MAX_TEXT_PREVIEW_BYTES -> PhoneState(
            TetherIcons.FileText, tr("File is too large to preview"), tr("Text preview is limited to 1 MB. The file remains unchanged."), preview = true, iconSize = 30.dp,
        )
        kind == PreviewKind.Text && state.previewLoading -> PhoneState(null, null, tr("Opening text preview…"), spinner = true, preview = true)
        kind == PreviewKind.Text && state.text != null -> CodeView(state.text!!, entry.name, notices)
        kind == PreviewKind.Unsupported -> PhoneState(
            TetherIcons.File, tr("No safe inline preview"), tr("This file type is shown as metadata only. The browser is read-only."), preview = true, iconSize = 30.dp,
        )
    }
}

/** `.is-stage` (globals.css 2895): 24 dp tiles of four 12 dp squares, [a] on the diagonal and [b] on the other. */
internal fun Modifier.checkerboard(a: Color, b: Color): Modifier = this.drawBehind {
    val cell = 12.dp.toPx()
    var y = 0
    while (y * cell < size.height) {
        var x = 0
        while (x * cell < size.width) {
            drawRect(if ((x + y) % 2 == 0) a else b, Offset(x * cell, y * cell), Size(cell, cell))
            x++
        }
        y++
    }
}
