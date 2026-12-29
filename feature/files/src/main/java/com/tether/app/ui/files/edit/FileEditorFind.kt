package com.tether.app.ui.files.edit

import com.tether.app.protocol.i18n.I18n
import com.tether.app.ui.files.FilesPhrases
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.KeyClasses
import com.tether.app.ui.components.TetherDialogSurface
import com.tether.app.ui.components.TetherInputWell
import com.tether.app.ui.components.TetherKey
import com.tether.app.ui.components.dialogScrim
import com.tether.app.ui.files.IconKey
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt
import com.tether.app.ui.text.SafeText

object FindTags {
    const val Bar = "file-editor-find"
    const val Close = "file-editor-find-close"
    const val Query = "file-editor-find-query"
    const val Count = "file-editor-find-count"
    const val Previous = "file-editor-find-prev"
    const val Next = "file-editor-find-next"
    const val MatchCase = "file-editor-find-case"
    const val WholeWord = "file-editor-find-word"
    const val Regex = "file-editor-find-regex"
    const val ReplaceToggle = "file-editor-find-replace-toggle"
    const val Replacement = "file-editor-find-replacement"
    const val ReplaceOne = "file-editor-find-replace"
    const val ReplaceAll = "file-editor-find-replace-all"
    const val Invalid = "file-editor-find-invalid"
    const val Paused = "file-editor-find-paused"
    const val KeepSearching = "file-editor-find-keep"
}

object FileEditorMoreTags {
    const val Find = "file-editor-find-open"
    const val KeyFind = "file-editor-key-find"
    const val Frame = "file-editor-frame"
    const val GoToLine = "file-editor-go-to-line"
    const val Thumb = "file-editor-thumb"
    const val Bubble = "file-editor-thumb-bubble"
    const val Compare = "file-editor-compare"
    const val CompareBack = "file-editor-compare-back"
    const val CompareRows = "file-editor-compare-rows"
    const val CompareLoading = "file-editor-compare-loading"
    const val SheetCompare = "file-editor-sheet-compare"
    const val CompareReload = "file-editor-compare-reload"
    const val CompareSaveOver = "file-editor-compare-save-over"
    fun gutter(i: Int) = "file-editor-gutter-$i"
}

internal fun grouped(n: Int): String = String.format(I18n.locale(Locale.US), "%,d", n)

/** The find bar: it replaces the top bar while it is open (spec 3.3.1). [onFieldFocus] tells the screen a find field has focus (the edit keys row hides). */
@Composable
internal fun FindBar(find: FindState, onFieldFocus: (Boolean) -> Unit) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(
        Modifier
            .fillMaxWidth()
            .background(t.css.bgPanel)
            .padding(4.dp)
            .testTag(FindTags.Bar)
            .semantics { isTraversalGroup = true },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconKey(TetherIcons.X, tr("Close find"), t.white, find::close, modifier = Modifier.requiredSize(48.dp).testTag(FindTags.Close), iconSize = 22.dp)
            FindField(
                value = find.options.query,
                onChange = find::setQuery,
                modifier = Modifier.weight(1f).height(44.dp).testTag(FindTags.Query),
                edge = if (find.invalid) t.danger else t.accent,
                edgeWidth = 2.dp,
                focusRequester = focus,
                onFocus = onFieldFocus,
                onGo = find::next,
                mono = true,
                label = tr("Find"),
            )
            Text(
                find.countText,
                color = t.faint,
                maxLines = 1,
                style = TextStyle(fontFamily = type.ui, fontSize = 12.5.sp, fontWeight = FontWeight(600)),
                modifier = Modifier.padding(horizontal = 6.dp).testTag(FindTags.Count).semantics { liveRegion = LiveRegionMode.Polite },
            )
            IconKey(TetherIcons.ChevronUp, tr("Previous match"), t.white, find::previous, modifier = Modifier.requiredSize(48.dp).testTag(FindTags.Previous), iconSize = 22.dp)
            IconKey(TetherIcons.ChevronDown, tr("Next match"), t.white, find::next, modifier = Modifier.requiredSize(48.dp).testTag(FindTags.Next), iconSize = 22.dp)
        }
        if (find.invalid) {
            Text(
                tr("Not a valid pattern"),
                color = t.danger,
                style = TextStyle(fontFamily = type.ui, fontSize = 13.sp),
                modifier = Modifier.padding(start = 56.dp, bottom = 4.dp).testTag(FindTags.Invalid).semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        if (find.pausedPercent >= 0) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp).testTag(FindTags.Paused).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr("Still searching · {pausedPercent} % of the file", "pausedPercent" to find.pausedPercent),
                    color = t.faint,
                    modifier = Modifier.weight(1f),
                    style = TextStyle(fontFamily = type.ui, fontSize = 13.sp),
                )
                Box(
                    Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = find::keepSearching).padding(horizontal = 12.dp).testTag(FindTags.KeepSearching),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tr("Keep searching"), color = t.white, style = TextStyle(fontFamily = type.ui, fontSize = 13.5.sp, fontWeight = FontWeight(650)))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ToggleChip(tr("Match case"), find.options.matchCase, find::toggleMatchCase, Modifier.testTag(FindTags.MatchCase))
            ToggleChip(tr("Whole word"), find.options.wholeWord, find::toggleWholeWord, Modifier.testTag(FindTags.WholeWord))
            ToggleChip(tr("Regex"), find.options.regex, find::toggleRegex, Modifier.testTag(FindTags.Regex))
            Box(Modifier.weight(1f))
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = find::toggleReplace)
                    .padding(horizontal = 12.dp)
                    .testTag(FindTags.ReplaceToggle)
                    .semantics { contentDescription = if (find.replaceOpen) tr("Hide replace") else tr("Show replace") },
                contentAlignment = Alignment.Center,
            ) {
                Text(if (find.replaceOpen) tr("Replace ▴") else tr("Replace ▾"), color = t.white, style = TextStyle(fontFamily = type.ui, fontSize = 13.5.sp, fontWeight = FontWeight(650)))
            }
        }
        if (find.replaceOpen) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FindField(
                    value = find.replacement,
                    onChange = find::enterReplacement,
                    modifier = Modifier.weight(1f).height(44.dp).testTag(FindTags.Replacement),
                    edge = t.lineStrong,
                    edgeWidth = 1.dp,
                    focusRequester = null,
                    onFocus = onFieldFocus,
                    onGo = find::replaceOne,
                    mono = true,
                    label = tr("Replace with"),
                )
                TextKey(tr("Replace"), find::replaceOne, Modifier.testTag(FindTags.ReplaceOne))
                TextKey(tr("Replace all"), find::replaceAll, Modifier.testTag(FindTags.ReplaceAll))
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
}

@Composable
private fun FindField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier,
    edge: androidx.compose.ui.graphics.Color,
    edgeWidth: androidx.compose.ui.unit.Dp,
    focusRequester: FocusRequester?,
    onFocus: (Boolean) -> Unit,
    onGo: () -> Unit,
    mono: Boolean,
    label: String,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    // The caret sits at the END of a query that was set from outside (a picked selection pre-fills it), so typing on appends.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    BasicTextField(
        value = field,
        onValueChange = { next -> field = next; if (next.text != value) onChange(next.text) },
        singleLine = true,
        textStyle = TextStyle(fontFamily = if (mono) type.mono else type.ui, fontSize = 15.sp, color = t.white, fontFeatureSettings = "liga 0, calt 0"),
        cursorBrush = SolidColor(t.white),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Text, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onGo() }),
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { onFocus(it.isFocused) }
            .semantics { contentDescription = label },
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxSize().border(edgeWidth, edge, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { inner() }
        },
    )
}

@Composable
private fun ToggleChip(label: String, on: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    val t = LocalTetherTokens.current
    Box(
        modifier
            .heightIn(min = 48.dp)
            .toggleable(value = on, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(end = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val shape = RoundedCornerShape(8.dp)
        Box(
            Modifier
                .height(32.dp)
                .clip(shape)
                .background(if (on) t.accentWash else t.css.bgPanel)
                .border(1.dp, if (on) t.accent else t.lineStrong, shape)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = if (on) t.white else t.ink, style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 12.5.sp, fontWeight = FontWeight(650)))
        }
    }
}

@Composable
private fun TextKey(label: String, onClick: () -> Unit, modifier: Modifier) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .border(1.dp, t.lineStrong, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = t.white, maxLines = 1, style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 14.sp, fontWeight = FontWeight(700)))
    }
}

/** Ctrl+Alt+G (the web's hardware-keyboard gotoLine): title `Go to line`, field `Line number`, button `Go`. */
@Composable
internal fun GoToLinePrompt(state: FileEditorState, value: String, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    Box(
        modifier
            .fillMaxSize()
            .background(dialogScrim(t))
            .pointerInput(Unit) { detectTapGestures { state.closeGoToLine() } },
        contentAlignment = Alignment.Center,
    ) {
        TetherDialogSurface(
            modifier = Modifier.pointerInput(Unit) { detectTapGestures { } }.testTag(FileEditorMoreTags.GoToLine),
            title = tr("Go to line"),
            footer = {
                TetherKey(onClick = state::closeGoToLine, classes = KeyClasses.ButtonSecondary, label = tr("Cancel"))
                TetherKey(onClick = state::submitGoToLine, classes = KeyClasses.ButtonPrimary, label = tr("Go"), enabled = value.isNotEmpty())
            },
        ) {
            TetherInputWell(
                value = value,
                onValueChange = state::enterGoToLine,
                singleLine = true,
                placeholder = tr("Line number"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { state.submitGoToLine() }),
                modifier = Modifier.fillMaxWidth().padding(top = t.css.spaceMd).semantics { contentDescription = tr("Line number") },
            )
        }
    }
}

/** What the fast-scroll thumb needs to know (pure, so it is tested without a screen). */
object FastScroll {
    /** The thumb shows on a file taller than about ten screens. */
    const val SCREENS = 10

    fun isLong(lineCount: Int, viewportPx: Float, linePx: Float): Boolean = viewportPx > 0f && lineCount * linePx > SCREENS * viewportPx

    /** The 0-based line a thumb at [fraction] of its travel stands for. */
    fun lineFor(fraction: Float, lineCount: Int): Int = (fraction.coerceIn(0f, 1f) * (lineCount - 1).coerceAtLeast(0)).roundToInt()

    fun fractionOf(line: Int, lineCount: Int): Float = if (lineCount <= 1) 0f else (line.toFloat() / (lineCount - 1)).coerceIn(0f, 1f)
}

/** Scroll so the 0-based [line] is at the top: its block, then down by the lines before it (a soft-wrapped line makes this a close estimate, not exact). */
internal suspend fun LazyListState.scrollToLine(doc: EditorDocument, line: Int, linePx: Float) {
    val b = doc.blockAt(doc.lineStartOffset(line))
    val within = (line - doc.firstLine(b)).coerceAtLeast(0)
    scrollToItem(b, (within * linePx).toInt())
}

/**
 * The fast-scroll thumb (6 dp drawn, 48 dp touch area) on a file taller than about ten screens, with the line
 * bubble while it is dragged. [previewLine] (1-based) forces it on with the bubble, for a capture.
 */
@Composable
internal fun BoxScope.FastScrollThumb(lazy: LazyListState, doc: EditorDocument, previewLine: Int? = null) {
    val t = LocalTetherTokens.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var heightPx by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragLine by remember { mutableIntStateOf(0) }
    var recent by remember { mutableStateOf(false) }
    val scrolling = lazy.isScrollInProgress
    LaunchedEffect(scrolling, dragging) {
        if (scrolling || dragging) recent = true else { delay(1200); recent = false }
    }
    val total = doc.lineCount
    val thumbPx = with(density) { 48.dp.toPx() }
    val linePx = with(density) { 24.dp.toPx() }
    val long = FastScroll.isLong(total, heightPx.toFloat(), linePx)
    Box(Modifier.matchParentSizeCompat().onSizeChanged { heightPx = it.height })
    if (!long) return
    val visible = dragging || recent || previewLine != null
    if (!visible) return
    val topLine = when {
        dragging -> dragLine
        previewLine != null -> (previewLine - 1).coerceIn(0, total - 1)
        else -> (doc.firstLine(lazy.firstVisibleItemIndex.coerceIn(0, doc.blockCount - 1))).coerceIn(0, total - 1)
    }
    val travel = (heightPx - thumbPx).coerceAtLeast(1f)
    val y = (FastScroll.fractionOf(topLine, total) * travel).roundToInt()
    Box(
        Modifier
            .align(Alignment.TopEnd)
            .offset { IntOffset(0, y) }
            .size(48.dp)
            .testTag(FileEditorMoreTags.Thumb)
            .pointerInput(total, heightPx) {
                detectVerticalDragGestures(
                    onDragStart = {
                        dragging = true
                        dragFraction = FastScroll.fractionOf(topLine, total)
                        dragLine = topLine
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        dragFraction = (dragFraction + amount / travel).coerceIn(0f, 1f)
                        val line = FastScroll.lineFor(dragFraction, total)
                        dragLine = line
                        scope.launch { lazy.scrollToLine(doc, line, linePx) }
                    },
                )
            },
    ) {
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 2.dp).width(6.dp).height(48.dp).background(t.faint, RoundedCornerShape(3.dp)))
    }
    if (dragging || previewLine != null) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(-with(density) { 22.dp.roundToPx() }, y + with(density) { 4.dp.roundToPx() }) }
                .shadow(6.dp, RoundedCornerShape(10.dp))
                .background(t.css.inkStrong, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag(FileEditorMoreTags.Bubble)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Text(
                tr("Line {grouped} of {grouped2}", "grouped" to grouped(topLine + 1), "grouped2" to grouped(total)),
                color = t.css.bgPanel,
                style = TextStyle(fontFamily = LocalTetherTypography.current.ui, fontSize = 13.sp, fontWeight = FontWeight(650)),
            )
        }
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.fillMaxSize()

/** The read-only comparison route (spec 3.3.3 Compare): legend, word gutter, folded runs, [Reload from disk | Save over it]; Back returns to editing. */
@Composable
internal fun CompareScreen(state: FileEditorState, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val result = state.comparison
    Column(
        modifier
            .fillMaxSize()
            .background(t.graphite)
            .statusBarsPadding()
            .pointerInput(Unit) { detectTapGestures { } }
            .testTag(FileEditorMoreTags.Compare)
            .semantics { paneTitle = tr("Compare"); isTraversalGroup = true },
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconKey(TetherIcons.ArrowLeft, tr("Back to editing"), t.white, state::closeCompare, modifier = Modifier.requiredSize(48.dp).testTag(FileEditorMoreTags.CompareBack), iconSize = 22.dp)
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(
                    tr("Compare"),
                    color = t.white,
                    style = TextStyle(fontFamily = type.ui, fontSize = 18.sp, fontWeight = FontWeight(650)),
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    if (result == null) tr("{name} · Comparing…", "name" to SafeText.exact(state.name)) else FilesPhrases.linesDiffer(SafeText.exact(state.name), result.changedLines, grouped(result.changedLines)),
                    color = t.faint,
                    maxLines = 1,
                    style = TextStyle(fontFamily = type.ui, fontSize = 13.sp),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = t.white, fontWeight = FontWeight.Bold)) { append(tr("disk −")) }
                append(tr(" the file on disk now · "))
                withStyle(SpanStyle(color = t.white, fontWeight = FontWeight.Bold)) { append(tr("yours +")) }
                append(tr(" your unsaved edits · Unchanged lines are plain."))
            },
            color = t.faint,
            style = TextStyle(fontFamily = type.ui, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight(500)),
            modifier = Modifier.fillMaxWidth().background(t.css.bgPanel).padding(horizontal = 16.dp, vertical = 10.dp),
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
        Box(Modifier.weight(1f).fillMaxWidth().background(t.css.bgPanel)) {
            if (result == null) {
                Text(
                    tr("Comparing…"),
                    color = t.faint,
                    textAlign = TextAlign.Center,
                    style = TextStyle(fontFamily = type.ui, fontSize = 14.sp),
                    modifier = Modifier.align(Alignment.Center).testTag(FileEditorMoreTags.CompareLoading).semantics { liveRegion = LiveRegionMode.Polite },
                )
            } else {
                LazyColumn(Modifier.fillMaxSize().testTag(FileEditorMoreTags.CompareRows).semantics { contentDescription = tr("Differences between the file on disk and your edits") }) {
                    items(result.rows) { row -> DiffRow(row) }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(t.graphite)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                WideButton(tr("Reload from disk"), primary = false, onClick = state::reloadFromDisk, modifier = Modifier.weight(1f).testTag(FileEditorMoreTags.CompareReload))
                WideButton(tr("Save over it"), primary = false, onClick = state::saveOver, modifier = Modifier.weight(1f).testTag(FileEditorMoreTags.CompareSaveOver))
            }
        }
    }
}

@Composable
private fun DiffRow(row: CompareRow) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val mono = TextStyle(fontFamily = type.mono, fontSize = 14.sp, lineHeight = 22.sp, fontFeatureSettings = "liga 0, calt 0")
    val word: String
    val text: String
    val bg: androidx.compose.ui.graphics.Color
    val ink: androidx.compose.ui.graphics.Color
    when (row) {
        is CompareRow.Del -> { word = tr("disk −"); text = row.text; bg = t.css.dangerBg; ink = t.danger }
        is CompareRow.Add -> { word = tr("yours +"); text = row.text; bg = t.css.runBg; ink = t.css.run }
        is CompareRow.Ctx -> { word = ""; text = row.text; bg = androidx.compose.ui.graphics.Color.Transparent; ink = t.white }
        is CompareRow.More -> { word = "…"; text = FilesPhrases.unchangedLines(row.count, grouped(row.count)); bg = androidx.compose.ui.graphics.Color.Transparent; ink = t.faint }
    }
    Row(Modifier.fillMaxWidth().background(bg).height(IntrinsicSize.Min).heightIn(min = 22.dp).semantics(mergeDescendants = true) {}) {
        Box(Modifier.width(64.dp).padding(end = 8.dp).align(Alignment.Top), contentAlignment = Alignment.TopEnd) {
            Text(
                word,
                color = if (row is CompareRow.Ctx || row is CompareRow.More) t.faint else ink,
                maxLines = 1,
                style = TextStyle(fontFamily = type.mono, fontSize = 11.sp, lineHeight = 22.sp),
            )
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(t.line))
        Text(
            text.ifEmpty { " " },
            color = ink,
            style = mono,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
    }
}
