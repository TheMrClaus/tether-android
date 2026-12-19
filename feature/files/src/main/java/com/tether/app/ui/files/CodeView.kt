package com.tether.app.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.ui.text.CopyNotices
import com.tether.app.ui.text.SafeCopyClipboard
import com.tether.app.ui.text.SafeText
import com.tether.app.ui.text.codeDirection
import com.tether.app.ui.text.styledDisplay
import com.tether.app.ui.text.tokenStyle
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.syntax
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTokens
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** Where the syntax pass runs (a test swaps it for an unconfined one so a golden is deterministic). */
internal var syntaxDispatcher: CoroutineDispatcher = newSyntaxDispatcher()

/** R6: one syntax pass at a time (a cancelled pass may still be inside a native regex call; it never runs beside the next one). */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal fun newSyntaxDispatcher(): CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)

/** One drawn source line: its piece, the offset of its first character in the text and its syntax spans in line offsets. */
internal class CodeLine(val piece: PreviewPiece, val start: Int, val spans: List<SyntaxSpan>)

internal fun codeLines(text: String, spans: List<SyntaxSpan>): List<CodeLine> {
    val all = previewPieces(text)
    // A trailing "\n" adds no line (web `splitCodeLines`).
    val pieces = if (text.endsWith("\n") && all.size > 1) all.dropLast(1) else all
    val out = ArrayList<CodeLine>(pieces.size)
    var offset = 0
    var from = 0
    for (piece in pieces) {
        val end = offset + piece.text.length
        val local = ArrayList<SyntaxSpan>(0)
        while (from < spans.size && spans[from].end <= offset) from++
        var i = from
        while (i < spans.size && spans[i].start < end) {
            val s = spans[i]
            local += s.copy(start = maxOf(s.start, offset) - offset, end = minOf(s.end, end) - offset)
            i++
        }
        out += CodeLine(piece, offset, local)
        offset = end + piece.end.length
    }
    return out
}

internal fun com.tether.app.ui.theme.SyntaxColors.colorOf(role: SyntaxRole): Color = when (role) {
    SyntaxRole.Keyword -> keyword
    SyntaxRole.Str -> string
    SyntaxRole.Type -> type
    SyntaxRole.Number -> number
    SyntaxRole.Comment -> comment
    SyntaxRole.Punct -> punct
}

/**
 * One drawn line (the code rule, tabs at two columns, its line-break marker) with the syntax colours added. The colours are
 * spans only: the text is exactly [PreviewCopy.display]; the SafeText token style is added last, so it wins over a colour.
 * A line whose per-run display does not concatenate to the whole display (a token run cut by a boundary) stays uncoloured.
 */
internal fun styledCodeLine(line: CodeLine, last: Boolean, t: TetherTokens): AnnotatedString {
    val full = PreviewCopy.display(line.piece, last)
    val tokens = styledDisplay(full, tokenStyle(t))
    if (line.spans.isEmpty()) return tokens
    val runs = ArrayList<Pair<Int, Int>>() // display ranges of the coloured runs
    val shown = StringBuilder()
    var at = 0
    val text = line.piece.text
    fun plain(to: Int) {
        if (to > at) shown.append(SafeText.code(text.substring(at, to)).replace("\t", PreviewCopy.TAB))
    }
    for (span in line.spans) {
        plain(span.start)
        val from = shown.length
        shown.append(SafeText.code(text.substring(span.start, span.end)).replace("\t", PreviewCopy.TAB))
        runs += from to shown.length
        at = span.end
    }
    plain(text.length)
    val tail = full.substring(minOf(full.length, SafeText.code(text).replace("\t", PreviewCopy.TAB).length))
    if (shown.toString() + tail != full) return tokens
    return AnnotatedString.Builder(full.length).apply {
        append(full)
        line.spans.forEachIndexed { i, span ->
            val (s, e) = runs[i]
            addStyle(
                SpanStyle(
                    color = t.syntax.colorOf(span.role),
                    fontWeight = if (span.weight > 0) FontWeight(span.weight) else null,
                    fontStyle = if (span.italic) FontStyle.Italic else null,
                ),
                s, e,
            )
        }
        tokens.spanStyles.forEach { addStyle(it.item, it.start, it.end) }
    }.toAnnotatedString()
}

/**
 * The web's code view (workspace-file-browser.tsx 148-339; globals.css 2933-2967): a fixed gutter of line numbers, the code
 * on `--syntax-bg` at mono 13 sp / 20 sp, no wrap (it scrolls both ways, the gutter stays), the syntax colours swapped in
 * once ready, an optional highlighted [target] line range (the viewer from chat). The Android safety layer stays: the
 * code-safe display (tokens, LTR lines), lazy rows, long-line pieces and the exact-source copy.
 */
@Composable
fun CodeView(
    text: String,
    name: String,
    notices: CopyNotices,
    modifier: Modifier = Modifier,
    target: IntRange? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val spans by produceState(emptyList<SyntaxSpan>(), text, name) {
        value = withContext(syntaxDispatcher) {
            val lang = SyntaxHighlighter.languageFor(name, SyntaxHighlighter.Flavour.Viewer)
            if (lang == null || text.length > SyntaxHighlighter.LIMIT_VIEWER) emptyList()
            else SyntaxHighlighter.highlight(text, lang, SyntaxHighlighter.Flavour.Viewer, cancelled = { !isActive })
        }
    }
    val lines = remember(text, spans) { codeLines(text, spans) }
    val numbers = remember(lines) { lineNumbers(lines) }
    val digits = remember(numbers) { maxOf(numbers.maxOrNull() ?: 1, 1).toString().length }
    val style = TextStyle(fontFamily = type.mono, fontSize = 13.sp, lineHeight = 20.sp, textDirection = codeDirection)
    val measurer: TextMeasurer = rememberTextMeasurer()
    val advance = remember(style) { measurer.measure("0", style.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)).size.width.toFloat() }
    val density = LocalDensity.current
    val widest = remember(lines) { lines.maxOfOrNull { it.piece.text.replace("\t", "  ").length } ?: 0 }
    val codeWidthPx = widest * advance + with(density) { 16.dp.toPx() }
    var hx by remember { mutableFloatStateOf(0f) }
    val numberWidth = with(density) { (advance * digits).toDp() }
    val tokens = tokenStyle(t)
    val clipboard = LocalClipboard.current
    val safeClipboard = remember(clipboard, notices) { PreviewCopy.Clipboard(SafeCopyClipboard(clipboard, notices)) }
    val listState = rememberLazyListState()
    LaunchedEffect(target, lines.size) {
        val range = target ?: return@LaunchedEffect
        val visible = listState.layoutInfo.viewportSize.height / with(density) { 20.sp.toPx() }
        val mid = (range.first + range.last) / 2.0 - 1
        listState.scrollToItem(maxOf(0, (mid - visible / 2).toInt()).coerceAtMost(maxOf(lines.size - 1, 0)))
    }
    CompositionLocalProvider(LocalClipboard provides safeClipboard) {
        SelectionContainer {
            androidx.compose.foundation.layout.BoxWithConstraints(modifier.testTag(FileBrowserTags.Text).fillMaxSize().background(t.syntax.bg)) {
                val gutterPx = with(density) { (28.dp).toPx() } + advance * maxOf(digits, 3)
                val viewportPx = with(density) { maxWidth.toPx() } - gutterPx
                val max = (codeWidthPx - viewportPx).coerceAtLeast(0f)
                val scrollable = rememberScrollableState { delta ->
                    val next = (hx - delta).coerceIn(0f, max)
                    val consumed = hx - next
                    hx = next
                    consumed
                }
                LazyColumn(Modifier.fillMaxSize().scrollable(scrollable, Orientation.Horizontal), state = listState) {
                    item { Box(Modifier.height(8.dp)) }
                    itemsIndexed(lines) { index, line ->
                        val inTarget = target != null && numbers[index] in target
                        val rowBg = if (inTarget) t.css.accentSoft else Color.Transparent
                        Row(Modifier.fillMaxWidth().height(20.dp).background(rowBg)) {
                            DisableSelection {
                                Box(
                                    Modifier
                                            .background(if (inTarget) t.css.accentSoft else t.syntax.bg)
                                        .padding(start = 16.dp, end = 12.dp),
                                ) {
                                    Text(
                                        if (numbers[index] == 0) "" else numbers[index].toString(),
                                        color = if (inTarget) t.accent else t.syntax.gutter,
                                        style = style.copy(fontFeatureSettings = "tnum", fontWeight = if (inTarget) FontWeight(600) else null, textAlign = TextAlign.End),
                                        maxLines = 1,
                                        modifier = Modifier.width(numberWidth),
                                    )
                                }
                            }
                            Box(Modifier.weight(1f).clipToBounds()) {
                                val shown = remember(line, spans, t, index == lines.lastIndex) { styledCodeLine(line, index == lines.lastIndex, t) }
                                Text(
                                    shown,
                                    color = t.syntax.ink,
                                    style = style,
                                    softWrap = false,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .layout { measurable, constraints ->
                                            val p = measurable.measure(constraints.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity))
                                            layout(constraints.maxWidth, p.height) {
                                                p.place(IntOffset(-hx.toInt(), 0))
                                            }
                                        }
                                        .padding(end = 16.dp),
                                )
                            }
                        }
                    }
                    item { Box(Modifier.height(8.dp)) }
                }
            }
        }
    }
}

/** The gutter numbers: a long line's later pieces carry none (0): they are not lines. */
internal fun lineNumbers(lines: List<CodeLine>): IntArray {
    val out = IntArray(lines.size)
    var n = 0
    lines.forEachIndexed { i, _ -> if (i == 0 || lines[i - 1].piece.end.isNotEmpty()) { n++; out[i] = n } }
    return out
}
