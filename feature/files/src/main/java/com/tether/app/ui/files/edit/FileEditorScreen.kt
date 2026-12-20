package com.tether.app.ui.files.edit

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.ui.files.FileFormat
import com.tether.app.ui.files.IconKey
import com.tether.app.ui.files.StateBlock
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.syntax
import com.tether.app.ui.files.SyntaxHighlighter
import com.tether.app.ui.files.syntaxDispatcher
import com.tether.app.ui.files.SyntaxSpan
import com.tether.app.ui.files.colorOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.drawWithContent
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

object FileEditorTags {
    const val Screen = "file-editor"
    const val Back = "file-editor-back"
    const val Edited = "file-editor-edited"
    const val Meta = "file-editor-meta"
    const val Status = "file-editor-status"
    const val Loading = "file-editor-loading"
    const val Failed = "file-editor-failed"
    const val TryAgain = "file-editor-try-again"
    const val Body = "file-editor-body"
    const val Keys = "file-editor-keys"
    const val SaveRow = "file-editor-save-row"
    const val Save = "file-editor-save"
    const val Discard = "file-editor-discard"
    const val StopEditing = "file-editor-stop"
    fun block(i: Int) = "file-editor-block-$i"
}

/** The editor's body text: 16 sp over 24 sp (studio.css 981-982, phone), mono, ligatures off so a caret never lands inside a `=>` glyph. */
@Composable
internal fun editorTextStyle(): TextStyle {
    val t = LocalTetherTokens.current
    return TextStyle(
        fontFamily = LocalTetherTypography.current.mono,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        // No trim: every row of every block keeps its full 24 sp, so the pitch stays steady across a block join.
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None),
        color = t.syntax.ink,
        fontFeatureSettings = "liga 0, calt 0",
        textDirection = TextDirection.Ltr,
    )
}

/** "YAML", "Log", "Text": the meta line's name for a file's kind (no highlighting is implied). */
internal fun languageOf(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "yaml", "yml" -> "YAML"
        "json" -> "JSON"
        "md", "markdown" -> "Markdown"
        "ts", "tsx" -> "TypeScript"
        "js", "mjs", "cjs", "jsx" -> "JavaScript"
        "kt", "kts" -> "Kotlin"
        "py" -> "Python"
        "sh", "bash", "zsh" -> "Shell"
        "toml" -> "TOML"
        "css" -> "CSS"
        "html", "htm" -> "HTML"
        "xml" -> "XML"
        "rs" -> "Rust"
        "go" -> "Go"
        "java" -> "Java"
        "sql" -> "SQL"
        "log" -> "Log"
        else -> "Text"
    }
}

/** The meta line (web file-edit-panel.tsx:343-357): "TypeScript · 4 lines · UTF-8 · LF · Line 1, column 1". */
internal fun metaLine(state: FileEditorState): String {
    val doc = state.document ?: return "${languageOf(state.name)} · Opening…"
    val parts = ArrayList<String>()
    parts += languageOf(state.name)
    val empty = doc.length == 0
    val lines = if (empty) 0 else doc.lineCount - if (doc.endsWithNewline()) 1 else 0
    parts += if (empty) "empty" else "${grouped(lines)} ${if (lines == 1) "line" else "lines"}"
    parts += if (state.read?.bom == true) "UTF-8 with BOM" else "UTF-8"
    parts += when (doc.eol) {
        "crlf" -> "CRLF"
        "mixed" -> "Mixed line endings"
        else -> "LF"
    }
    if (!empty && !doc.endsWithNewline()) parts += "no final newline"
    if ((state.read?.size ?: 0L) > SyntaxHighlighter.LIMIT_EDITOR) parts += "highlighting off over 1 MB"
    if (state.read?.isLink == true) parts += "link"
    parts += "Line ${grouped(doc.lineOf(doc.focus) + 1)}, column ${grouped(doc.columnOf(doc.focus))}"
    return parts.joinToString(" · ")
}

/**
 * The status line above the save row (web file-edit-panel.tsx:360-371): "Saving…", "N lines changed" / "Unsaved changes",
 * "Created x · nothing to save yet", else "No changes". [changed] is the debounced line count (null until it is known).
 */
internal fun statusLine(state: FileEditorState, changed: Int?): String = when {
    state.saving -> "Saving…"
    state.dirty -> if (changed == null || (state.read?.size ?: 0L) > SyntaxHighlighter.LIMIT_EDITOR) "Unsaved changes" else "${grouped(changed)} ${if (changed == 1) "line" else "lines"} changed"
    state.isNew -> "Created ${state.name} · nothing to save yet"
    else -> "No changes"
}

/**
 * The full-screen editor (spec 3.3.3): top bar, the block list (one continuous text), the save row, the keys row
 * while the keyboard is up, and the bottom bar. [showKeys] forces the keys row for a capture.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileEditorScreen(
    state: FileEditorState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    loadingDelayMs: Long = 400,
    showKeys: Boolean? = null,
    /** A capture of the fast-scroll thumb with its bubble: the 1-based line the thumb stands at. */
    scrollThumbPreview: Int? = null,
) {
    val t = LocalTetherTokens.current
    @Suppress("UNUSED_VARIABLE") val rev = state.revision
    val snackbar = remember { SnackbarHostState() }
    val doc = state.document
    LaunchedEffect(state.snackSeq) {
        val message = state.snack ?: return@LaunchedEffect
        val undo = state.snackUndo
        state.snackShown()
        if (undo == null) {
            snackbar.showSnackbar(message, duration = SnackbarDuration.Short)
        } else {
            // Undo stays for 10 s, as on the web (components/file-edit-panel.tsx setNoticeTimed(.., 10000)).
            val result = withTimeoutOrNull(10_000) { snackbar.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Indefinite) }
            if (result == SnackbarResult.ActionPerformed) undo()
            else if (result == null) snackbar.currentSnackbarData?.dismiss()
        }
    }
    var focused by remember { mutableStateOf(false) }
    var findFocused by remember { mutableStateOf(false) }
    var mixedDismissed by remember(state.path) { mutableStateOf(false) }
    val keysVisible = showKeys ?: !findFocused
    val overlay = state.guardOpen || state.namePrompt != null || state.goToLine != null || state.compareOpen || (state.sheetOpen && state.blocked)
    Box(Modifier.fillMaxSize().background(t.graphite)) {
        Column(
            modifier
                .fillMaxSize()
                .statusBarsPadding()
                .testTag(FileEditorTags.Screen)
                .editorShortcuts(state, onClose)
                .then(if (overlay) Modifier.clearAndSetSemantics { } else Modifier),
        ) {
            if (state.find.isOpen && state.phase == EditorPhase.Ready) {
                FindBar(state.find, onFieldFocus = { findFocused = it })
            } else {
                TopBar(state, onClose)
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
            }
            if (state.phase == EditorPhase.Ready) BandSlot(state, mixedDismissed, onDismissMixed = { mixedDismissed = true })
            when (state.phase) {
                EditorPhase.Opening -> OpeningBody(state, loadingDelayMs, Modifier.weight(1f))
                EditorPhase.Failed -> StateBlock(
                    TetherIcons.CircleAlert,
                    state.openFailure,
                    title = FileEditCopyTitle,
                    alert = true,
                    fill = true,
                    modifier = Modifier.weight(1f).testTag(FileEditorTags.Failed),
                    action = { WideButton("Try again", primary = false, onClick = state::retry, modifier = Modifier.testTag(FileEditorTags.TryAgain)) },
                )
                EditorPhase.Ready -> if (doc != null) {
                    EditorBody(state, doc, Modifier.weight(1f), onFocus = { focused = it }, scrollThumbPreview = scrollThumbPreview)
                }
            }
            if (state.phase == EditorPhase.Ready && doc != null) {
                Column(Modifier.navigationBarsPadding().imePadding()) {
                    Box(Modifier.fillMaxWidth()) {
                        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter)) { data ->
                            val tk = LocalTetherTokens.current
                            Snackbar(
                                containerColor = tk.css.inkStrong,
                                contentColor = tk.css.bgPanel,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                action = data.visuals.actionLabel?.let { label ->
                                    {
                                        Box(
                                            Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(role = Role.Button) { data.performAction() },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(label, color = if (tk.skin.isDark) androidx.compose.ui.graphics.Color(0xFF0369A1) else androidx.compose.ui.graphics.Color(0xFF38BDF8), style = TextStyle(fontWeight = FontWeight(600)))
                                        }
                                    }
                                },
                            ) { Text(data.visuals.message) }
                        }
                    }
                    if (keysVisible && !state.compareOpen) KeysRow(state)
                    StatusLine(state)
                    BottomBar(state, onClose)
                }
            }
        }
        if (state.compareOpen) CompareScreen(state)
        if (state.sheetOpen && state.blocked) ChoiceSheet(state)
        state.namePrompt?.let { NamePromptOverlay(state, it) }
        state.goToLine?.let { GoToLinePrompt(state, it) }
        if (state.guardOpen) GuardDialog(state)
    }
}

private const val FileEditCopyTitle = "Tether could not open this file for editing."

@Composable
private fun TopBar(state: FileEditorState, onClose: () -> Unit) {
    val t = LocalTetherTokens.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    state.name,
                    color = t.white,
                    style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 18.sp, fontWeight = FontWeight(650)),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                )
                if (state.dirty) EditedLabel("Edited") else if (state.isNew) EditedLabel("New file")
            }
            if (state.phase == EditorPhase.Ready) OverflowMenu(state)
            IconKey(TetherIcons.X, "Close file editor", t.white, { state.back(onClose) }, modifier = Modifier.requiredSize(48.dp).testTag(FileEditorTags.Back), iconSize = 22.dp)
        }
        // The meta line has the full width under the name (file-edit-panel.tsx:372), so the caret position is never cut.
        Text(
            metaLine(state),
            color = t.faint,
            style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 13.sp),
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).testTag(FileEditorTags.Meta),
        )
    }
}

@Composable
private fun OverflowMenu(state: FileEditorState) {
    val t = LocalTetherTokens.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconKey(TetherIcons.EllipsisVertical, "More actions", t.white, { open = true }, modifier = Modifier.requiredSize(48.dp).testTag(FileEditorSheetTags.Overflow), iconSize = 22.dp)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Find") },
                onClick = { open = false; state.find.open() },
                modifier = Modifier.heightIn(min = 48.dp).testTag(FileEditorMoreTags.MenuFind),
            )
            DropdownMenuItem(
                text = { Text("Go to line…") },
                onClick = { open = false; state.openGoToLine() },
                modifier = Modifier.heightIn(min = 48.dp).testTag(FileEditorMoreTags.MenuGoToLine),
            )
            DropdownMenuItem(
                text = { Text("Line numbers") },
                trailingIcon = if (state.lineNumbers) {
                    { androidx.compose.material3.Icon(TetherIcons.Check, contentDescription = "On", tint = t.white, modifier = Modifier.size(18.dp)) }
                } else null,
                onClick = { open = false; state.toggleLineNumbers() },
                modifier = Modifier.heightIn(min = 48.dp).testTag(FileEditorMoreTags.MenuLineNumbers),
            )
            DropdownMenuItem(
                text = { Text("New file") },
                onClick = { open = false; state.requestNewFile() },
                modifier = Modifier.heightIn(min = 48.dp).testTag(FileEditorSheetTags.MenuNewFile),
            )
            DropdownMenuItem(
                text = { Text("Save a copy…") },
                enabled = !state.saving,
                onClick = { open = false; state.openCopyPrompt() },
                modifier = Modifier.heightIn(min = 48.dp).testTag(FileEditorSheetTags.MenuSaveCopy),
            )
            DropdownMenuItem(
                text = { Text("Reload from disk") },
                enabled = !state.saving,
                onClick = { open = false; state.reloadFromDisk() },
                modifier = Modifier.heightIn(min = 48.dp).testTag(FileEditorSheetTags.MenuReload),
            )
        }
    }
}

@Composable
private fun EditedLabel(text: String) {
    val t = LocalTetherTokens.current
    Row(
        Modifier
            .border(1.dp, t.lineStrong, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag(FileEditorTags.Edited)
            .semantics(mergeDescendants = true) { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).background(t.white, CircleShape))
        Text(text, color = t.white, style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 13.sp, fontWeight = FontWeight(600)))
    }
}

@Composable
private fun OpeningBody(state: FileEditorState, delayMs: Long, modifier: Modifier) {
    val t = LocalTetherTokens.current
    var shown by remember { mutableStateOf(delayMs <= 0) }
    LaunchedEffect(Unit) {
        if (!shown) {
            delay(delayMs)
            shown = true
        }
    }
    Column(modifier.fillMaxWidth().testTag(FileEditorTags.Loading)) {
        // Nothing shows for the first 400 ms, so a small file never flashes a spinner.
        if (shown) {
            LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp), color = t.accent, trackColor = t.accentWash)
            Column(
                Modifier.fillMaxSize().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Opening ${state.name} for editing…",
                    color = t.white,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 18.sp, fontWeight = FontWeight(650)),
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                Text(
                    "Preparing the editor…",
                    color = t.faint,
                    style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 14.sp),
                )
            }
        }
    }
}

/** The block list: one continuous text over many small fields. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditorBody(state: FileEditorState, doc: EditorDocument, modifier: Modifier, onFocus: (Boolean) -> Unit, scrollThumbPreview: Int? = null) {
    val rev = state.revision
    val t = LocalTetherTokens.current
    val lazy = rememberLazyListState()
    val style = editorTextStyle()
    val gutterStyle = style.copy(color = t.syntax.gutter, fontFeatureSettings = "tnum, liga 0, calt 0")
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // file-editor.tsx 62: the gutter follows the digit count (the 3ch min-width sits inside the 28 px of padding and never binds).
    val digits = maxOf(doc.lineCount.toString().length, 1)
    val numbersWidth = with(density) { measurer.measure("9".repeat(digits), gutterStyle).size.width.toDp() }
    // file-editor.tsx 62: padding 0 12 0 16 around the numbers; with the numbers off the text keeps a plain 12 dp inset.
    val gutter = if (state.lineNumbers) 16.dp + numbersWidth + 12.dp else 12.dp
    LaunchedEffect(state.caretMoves) {
        if (state.caretMoves == 0) return@LaunchedEffect
        val b = doc.blockAt(doc.focus)
        val visible = lazy.layoutInfo.visibleItemsInfo.any { it.index == b }
        if (!visible) lazy.scrollToItem(b)
    }
    // Find shows its current match: the block holding it is scrolled in (the block row then brings the match itself into view).
    LaunchedEffect(state.find.jumpSeq) {
        if (state.find.jumpSeq == 0) return@LaunchedEffect
        val b = doc.blockAt(state.find.jumpOffset)
        if (lazy.layoutInfo.visibleItemsInfo.none { it.index == b }) lazy.scrollToItem(b)
    }
    // A new document (Reload from disk, Undo of it) starts its own rows.
    // D3-29: the colours of the whole document (multi-line constructs cross blocks), re-lexed per revision; a big document is lexed
    // off the main thread after a pause and keeps the last result meanwhile (spans only ever add colour: offsets never change).
    val spans = rememberEditorSpans(state, doc)
    var focused by remember { mutableStateOf(false) }
    androidx.compose.runtime.key(doc) {
        Box(
            modifier.fillMaxWidth().background(t.syntax.bg).drawWithContent {
                drawContent()
                // studio.css 932: a 2 dp accent frame inset over the editor while it has focus.
                if (focused) {
                    val w = 2.dp.toPx()
                    drawRect(t.accent, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w), style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                }
            }.testTag(FileEditorMoreTags.Frame).semantics { stateDescription = if (focused) "framed" else "plain" },
        ) {
            LazyColumn(state = lazy, modifier = Modifier.fillMaxSize().testTag(FileEditorTags.Body)) {
                items(count = doc.blockCount, key = { doc.blockId(it) }) { i ->
                    BlockRow(state, doc, i, rev, style, gutterStyle, gutter, spans) { f -> focused = f; onFocus(f) }
                }
            }
            FastScrollThumb(lazy, doc, scrollThumbPreview)
        }
    }
    LaunchedEffect(scrollThumbPreview) {
        if (scrollThumbPreview != null) lazy.scrollToLine(doc, scrollThumbPreview - 1, with(density) { 24.dp.toPx() })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockRow(
    state: FileEditorState,
    doc: EditorDocument,
    i: Int,
    revision: Int,
    style: TextStyle,
    gutterStyle: TextStyle,
    gutterWidth: androidx.compose.ui.unit.Dp,
    spans: List<SyntaxSpan>,
    onFocus: (Boolean) -> Unit,
) {
    val t = LocalTetherTokens.current
    val measurer = rememberTextMeasurer()
    // The revision keys the block's text: a parameter that is never read is left out of Compose's change check, and the row would not redraw after an edit.
    val text = remember(revision, doc.blockId(i)) { doc.blockText(i) }
    val start = doc.blockStart(i)
    // A block that ends in a line break would draw one empty layout row for it, and that row is not in the file: it is hidden
    // (the last block keeps its own, where a caret really can sit after the final break).
    val hideEnd = i != doc.blockCount - 1 && text.endsWith('\n')
    val shownLength = text.length - if (hideEnd) 1 else 0
    val caretHere = doc.blockAt(doc.focus) == i
    val sel = if (caretHere) TextRange((doc.anchor - start).coerceIn(0, text.length), (doc.focus - start).coerceIn(0, text.length)) else TextRange.Zero
    var value by remember(doc.blockId(i)) { mutableStateOf(TextFieldValue(text, sel)) }
    if (value.text != text || (caretHere && value.selection != sel)) value = TextFieldValue(text, sel)
    var layout by remember(doc.blockId(i)) { mutableStateOf<TextLayoutResult?>(null) }
    val focus = remember(doc.blockId(i)) { FocusRequester() }
    val bringIntoView = remember(doc.blockId(i)) { BringIntoViewRequester() }
    val imeUp = WindowInsets.isImeVisible
    val density = LocalDensity.current
    // Keyboard up: the caret line is brought into view with a 48 dp margin under it (the edit keys and the IME ride below the list).
    LaunchedEffect(caretHere, doc.focus, imeUp, layout) {
        val l = layout
        if (!caretHere || l == null || text.isEmpty()) return@LaunchedEffect
        val row = l.getLineForOffset((doc.focus - start).coerceIn(0, shownLength))
        val margin = with(density) { 48.dp.toPx() }
        runCatching { bringIntoView.bringIntoView(Rect(0f, l.getLineTop(row), 1f, l.getLineBottom(row) + margin)) }
    }
    LaunchedEffect(state.caretMoves, caretHere) {
        if (caretHere && state.caretMoves > 0) runCatching { focus.requestFocus() }
    }
    // Find's current match: this block brings it into view once it has a layout (no focus moves).
    val find = state.find
    LaunchedEffect(find.jumpSeq) {
        if (find.jumpSeq == 0) return@LaunchedEffect
        val at = find.jumpOffset - start
        if (at < 0 || at > text.length || (at == text.length && text.isNotEmpty() && i != doc.blockCount - 1)) return@LaunchedEffect
        val l = androidx.compose.runtime.snapshotFlow { layout }.filterNotNull().first()
        val row = l.getLineForOffset(at.coerceIn(0, shownLength))
        val margin = with(density) { 48.dp.toPx() }
        runCatching { bringIntoView.bringIntoView(Rect(0f, l.getLineTop(row), 1f, l.getLineBottom(row) + margin)) }
    }
    val transform = remember(doc.eol, hideEnd, spans, start, t) { CrDisplay(doc.eol, t.faint, hideEnd, t.syntax, spans, start) }
    val first = doc.firstLine(i)
    val last = first + text.count { it == '\n' }
    val activeLine = if (caretHere) doc.lineOf(doc.focus) else -1
    val washRange = doc.selectionInBlock(i)
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .drawBehind {
                // The selection wash of a range that spans blocks: drawn in every block it touches.
                val l = layout
                // D3-29 (file-editor.tsx 60/63): the active line's band spans the gutter cell and the text.
                if (l != null && caretHere && text.isNotEmpty()) {
                    val row = l.getLineForOffset((doc.focus - start).coerceIn(0, shownLength))
                    drawRect(t.tintSm, Offset(0f, l.getLineTop(row)), Size(size.width, l.getLineBottom(row) - l.getLineTop(row)))
                }
                if (l != null && washRange != null && !caretHere) {
                    val to = minOf(washRange.last + 1, shownLength)
                    if (washRange.first < to) drawPath(l.getPathForRange(washRange.first, to), t.accentWash)
                }
            },
    ) {
        Box(
            Modifier
                .width(gutterWidth)
                .fillMaxHeight()
                .then(
                    if (state.lineNumbers) {
                        Modifier.testTag(FileEditorMoreTags.gutter(i)).semantics {
                            // What the gutter draws, row by row ("-" for a row with no number): the rendered numbers, for the tests.
                            layout?.let { stateDescription = gutterNumbers(it, text, first, doc.startsLine(i)).joinToString(",") { n -> if (n < 0) "-" else n.toString() } }
                        }
                    } else Modifier,
                )
                .drawBehind {
                    val l = layout ?: return@drawBehind
                    if (!state.lineNumbers) return@drawBehind
                    val inset = 16.dp.toPx()
                    val gap = 12.dp.toPx()
                    gutterNumbers(l, text, first, doc.startsLine(i)).forEachIndexed { line, number ->
                        if (number < 0) return@forEachIndexed
                        val active = number - 1 == activeLine
                        val result = measurer.measure(number.toString(), gutterStyle.copy(color = if (active) t.css.inkStrong else t.syntax.gutter))
                        val x = size.width - gap - result.size.width
                        val y = l.getLineTop(line) + (l.getLineBottom(line) - l.getLineTop(line) - result.size.height) / 2f
                        drawText(result, topLeft = Offset(maxOf(inset, x), y))
                    }
                },
        )
        // The editor's selection (and the current find match, which find selects in its field) is the accent wash, not the platform blue.
        CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(handleColor = t.accent, backgroundColor = t.css.accentSoft)) {
        BasicTextField(
            value = value,
            onValueChange = { next ->
                value = next
                if (!state.saving) {
                    doc.applyFieldEdit(i, next.text, next.selection.start, next.selection.end)
                    state.touch()
                }
            },
            modifier = Modifier
                .weight(1f)
                .focusRequester(focus)
                .bringIntoViewRequester(bringIntoView)
                .onFocusChanged { onFocus(it.isFocused) }
                .testTag(FileEditorTags.block(i))
                .semantics {
                    contentDescription = "Edit ${state.name}"
                    stateDescription = "lines ${first + 1} to ${last + 1}"
                }
                .drawBehind {
                    val l = layout ?: return@drawBehind
                    if (find.isOpen) drawMatches(find, l, start, shownLength, t)
                },
            readOnly = state.saving,
            textStyle = style,
            cursorBrush = SolidColor(t.css.inkStrong),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Default,
            ),
            visualTransformation = transform,
            onTextLayout = { layout = it },
            decorationBox = { inner ->
                Box {
                    if (state.isNew && doc.length == 0) {
                        Text("Start typing. Enter adds a new line.", color = t.faint, style = style)
                    }
                    inner()
                }
            },
        )
        }
    }
}

/** The 1-based number each layout row of a block carries (-1 for a wrapped or continued row): the running count from the block's first line. */
internal fun gutterNumbers(l: TextLayoutResult, text: String, first: Int, startsLine: Boolean): List<Int> {
    val out = ArrayList<Int>(l.lineCount)
    var seen = 0
    var scanned = 0
    for (line in 0 until l.lineCount) {
        val from = l.getLineStart(line)
        while (scanned < from) {
            if (text[scanned] == '\n') seen++
            scanned++
        }
        val numbered = if (from == 0) startsLine else text[from - 1] == '\n'
        out += if (numbered) first + seen + 1 else -1
    }
    return out
}

/** A CR shows faint (`␍`) in a mixed file and not at all in a CRLF one; every offset stays the same. */
internal class CrDisplay(
    private val eol: String,
    private val faint: Color,
    private val hideEnd: Boolean = false,
    private val colors: com.tether.app.ui.theme.SyntaxColors? = null,
    /** The document's syntax spans (document offsets) and where this block starts in it. */
    private val spans: List<SyntaxSpan> = emptyList(),
    private val blockStart: Int = 0,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = if (hideEnd && text.text.endsWith('\n')) text.text.dropLast(1) else text.text
        val last = raw.length
        val mapping = if (!hideEnd) OffsetMapping.Identity else object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = minOf(offset, last)
            override fun transformedToOriginal(offset: Int) = offset
        }
        val painted = painted(raw)
        if (raw.indexOf('\r') < 0) return TransformedText(painted, mapping)
        val shown = buildAnnotatedString {
            for (ch in raw) {
                if (ch != '\r') append(ch)
                else if (eol == "crlf") append('​')
                else withStyle(SpanStyle(color = faint)) { append('␍') }
            }
        }
        // CR display swaps characters one for one, so the syntax spans (added after) keep their offsets.
        return TransformedText(shown.withSpans(raw.length), mapping)
    }

    private fun painted(raw: String): AnnotatedString = AnnotatedString(raw).withSpans(raw.length)

    private fun AnnotatedString.withSpans(length: Int): AnnotatedString {
        val c = colors
        if (c == null || spans.isEmpty()) return this
        return buildAnnotatedString {
            append(this@withSpans)
            for (s in spans) {
                val from = s.start - blockStart
                val to = s.end - blockStart
                if (to <= 0 || from >= length) continue
                addStyle(
                    SpanStyle(
                        color = c.colorOf(s.role),
                        fontWeight = if (s.weight > 0) FontWeight(s.weight) else null,
                        fontStyle = if (s.italic) androidx.compose.ui.text.font.FontStyle.Italic else null,
                    ),
                    from.coerceAtLeast(0), to.coerceAtMost(length),
                )
            }
        }
    }
}

/**
 * D3-29: the document's syntax spans for [rev], always lexed off the main thread (an untrusted file never blocks a keystroke).
 * A newer edit cancels the running pass (the regex stops at its next read) and a pass past its deadline falls back to plain.
 */
@Composable
private fun rememberEditorSpans(state: FileEditorState, doc: EditorDocument): List<SyntaxSpan> {
    val name = state.name
    val lang = SyntaxHighlighter.languageFor(name, SyntaxHighlighter.Flavour.Editor) ?: return emptyList()
    // R6: keyed on the text version, not the revision (a caret move bumps the revision and must not re-lex).
    val version = doc.textVersion
    val out by produceState(emptyList<SyntaxSpan>(), doc, version) {
        if (version > 0 && editDebounceMs > 0) kotlinx.coroutines.delay(editDebounceMs)
        // R6b: the cap is checked on the length first, so an over-limit document never builds its string.
        if (doc.length > SyntaxHighlighter.LIMIT_EDITOR) { value = emptyList(); return@produceState }
        val text = doc.text()
        value = if (text.length > SyntaxHighlighter.LIMIT_EDITOR) emptyList() else withContext(syntaxDispatcher) {
            SyntaxHighlighter.highlight(text, lang, SyntaxHighlighter.Flavour.Editor, cancelled = { !isActive })
        }
    }
    return out
}

/** The pause after an edit before a new pass starts (a test sets it to 0 so a golden is deterministic). */
internal var editDebounceMs = 120L

@Composable
private fun KeysRow(state: FileEditorState) {
    val t = LocalTetherTokens.current
    val doc = state.document
    Column(Modifier.fillMaxWidth().background(t.css.bgPanel).testTag(FileEditorTags.Keys)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EditKey("Tab", true, Modifier.weight(1f), state::indent)
            EditKey("Outdent", true, Modifier.weight(1f), state::outdent)
            EditKey("Undo", doc?.canUndo == true, Modifier.weight(1f), state::undo)
            EditKey("Redo", doc?.canRedo == true, Modifier.weight(1f), state::redo)
            EditKey("Find", true, Modifier.weight(1f).testTag(FileEditorMoreTags.KeyFind), state.find::open)
        }
    }
}

@Composable
private fun StatusLine(state: FileEditorState) {
    val t = LocalTetherTokens.current
    val doc = state.document ?: return
    val changed by produceState<Int?>(null, doc, doc.textVersion, state.dirty) {
        value = null
        if (!state.dirty) return@produceState
        delay(300)
        val disk = doc.baselineText()
        value = withContext(kotlinx.coroutines.Dispatchers.Default) { FileCompare.compare(disk, doc.text()).changedLines }
    }
    Box(Modifier.fillMaxWidth().background(t.graphite).padding(top = 8.dp), contentAlignment = Alignment.Center) {
        Text(
            statusLine(state, changed),
            color = t.faint,
            style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 14.sp),
            modifier = Modifier.testTag(FileEditorTags.Status).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

@Composable
private fun EditKey(label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    Box(
        modifier
            .heightIn(min = 48.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.48f }
            .clip(RoundedCornerShape(10.dp))
            .background(t.css.bgRaised)
            .border(1.dp, t.line, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = t.white, style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 14.sp, fontWeight = FontWeight(600)))
    }
}

@Composable
private fun BottomBar(state: FileEditorState, onClose: () -> Unit) {
    val t = LocalTetherTokens.current
    val dirty = state.dirty
    Column(Modifier.fillMaxWidth().background(t.graphite)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (dirty) {
                WideButton("Discard changes", primary = false, onClick = state::discard, modifier = Modifier.weight(1f).testTag(FileEditorTags.Discard), enabled = !state.saving)
            } else {
                WideButton("Stop editing", primary = false, onClick = onClose, modifier = Modifier.weight(1f).testTag(FileEditorTags.StopEditing))
            }
            WideButton(
                if (state.saving) "Saving…" else "Save",
                primary = true,
                onClick = state::saveOrChoose,
                modifier = Modifier.weight(1f).testTag(FileEditorTags.Save),
                enabled = dirty && !state.saving && !state.blocked,
            )
        }
    }
}

@Composable
internal fun WideButton(label: String, primary: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .graphicsLayer { alpha = if (enabled) 1f else 0.48f }
            .clip(shape)
            .then(if (primary) Modifier.background(t.accent) else Modifier.border(1.dp, t.lineStrong, shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (primary) t.accentInk else t.white,
            style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 16.sp, fontWeight = FontWeight(650)),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

/** A hardware keyboard: Ctrl+S saves, Ctrl+Z / Ctrl+Shift+Z / Ctrl+Y undo and redo, Ctrl+A / C / X / V act on the whole document. */
@Composable
private fun Modifier.editorShortcuts(state: FileEditorState, onClose: () -> Unit): Modifier {
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown || state.phase != EditorPhase.Ready) return@onPreviewKeyEvent false
        if (event.key == Key.Escape && !event.isCtrlPressed && state.find.isOpen) { state.find.close(); return@onPreviewKeyEvent true }
        if (!event.isCtrlPressed) return@onPreviewKeyEvent false
        val doc = state.document ?: return@onPreviewKeyEvent false
        when (event.key) {
            Key.F -> { state.find.open(); true }
            Key.S -> { state.saveOrChoose(); true }
            Key.Z -> { if (event.isShiftPressed) state.redo() else state.undo(); true }
            Key.Y -> { state.redo(); true }
            Key.A -> { doc.selectAll(); state.caretMoved(); true }
            Key.C -> {
                val text = doc.selectedText()
                if (text.isEmpty()) return@onPreviewKeyEvent false
                scope.launch { clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("text", text))) }
                true
            }
            Key.X -> {
                if (!doc.hasSelection) return@onPreviewKeyEvent false
                val text = doc.cut()
                scope.launch { clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("text", text))) }
                state.caretMoved()
                true
            }
            Key.V -> {
                scope.launch {
                    val pasted = clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (!pasted.isNullOrEmpty()) {
                        doc.paste(pasted)
                        state.caretMoved()
                    }
                }
                true
            }
            else -> false
        }
    }
}

/** The matches of an open find that fall in this block: a neutral outline, and the current one in accent. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMatches(
    find: FindState,
    layout: TextLayoutResult,
    blockStart: Int,
    blockLength: Int,
    t: com.tether.app.ui.theme.TetherTokens,
) {
    val m = find.matches
    if (m.count == 0) return
    val end = blockStart + blockLength
    var idx = m.firstEndingAfter(blockStart)
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())
    while (idx < m.count && m.starts[idx] < end) {
        val s = (maxOf(m.starts[idx], blockStart) - blockStart).coerceIn(0, blockLength)
        val e = (minOf(m.ends[idx], end) - blockStart).coerceIn(0, blockLength)
        if (e > s) {
            val path = layout.getPathForRange(s, e)
            val isCurrent = idx == find.current
            drawPath(path, if (isCurrent) t.accentWash else t.css.bgSubtle)
            drawPath(path, if (isCurrent) t.accent else t.lineStrong, style = stroke)
        }
        idx++
    }
}
