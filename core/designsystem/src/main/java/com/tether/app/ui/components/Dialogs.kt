package com.tether.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.tether.app.ui.theme.VisualStyle
import com.tether.app.ui.theme.CssShadow
import com.tether.app.ui.theme.LiquidGlassShapes
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.liquidGlassSurface

/**
 * Studio's dialog chrome is written as literals in studio.css (504-514), not tokens: 16px radius,
 * no border, `0 24px 80px rgb(16 30 58 / 0.2), 0 4px 16px rgb(16 30 58 / 0.08)`, and a
 * `rgb(16 25 44 / 0.34)` backdrop.
 */
object StudioDialog {
    val radius: Dp = 16.dp
    val shadows: List<CssShadow> = listOf(
        softShadow(24.dp, 80.dp, Color(16, 30, 58).copy(alpha = 0.2f)),
        softShadow(4.dp, 16.dp, Color(16, 30, 58).copy(alpha = 0.08f)),
    )
    val scrim: Color = Color(16, 25, 44).copy(alpha = 0.34f)
}

/** Studio's dialog width, `min(440px, 100vw - 32px)`. */
val DEFAULT_DIALOG_WIDTH: Dp = 440.dp

/**
 * The backdrop of studio.css's dialog family (folder, settings, confirm, schedule, settings sheet, file viewer): its literal
 * `rgb(16 25 44 / 0.34)`, light and dark (v0.2.40 studio.css:804-806, which outranks globals.css's `--scrim` by load order).
 */
fun dialogScrim(@Suppress("UNUSED_PARAMETER") t: TetherTokens): Color = StudioDialog.scrim

/** The backdrop of every other sheet and overlay (attach, step, draft, fork, search): classic draws the web's `--scrim`. */
fun sheetScrim(t: TetherTokens): Color = if (t.style == VisualStyle.Classic) t.scrim else StudioDialog.scrim

/** A dialog's case: classic = v0.2.40 studio.css:796-803 (graphite, 16px, no border, the literal shadow), else the glass overlay. */
private fun Modifier.dialogCase(t: TetherTokens): Modifier =
    if (t.style == VisualStyle.Classic) {
        cssSurface(RoundedCornerShape(StudioDialog.radius), t.graphite, shadows = StudioDialog.shadows)
    } else {
        liquidGlassSurface(shape = LiquidGlassShapes.dialog, elevated = true, overlay = true, refractBackdrop = false)
    }

/**
 * The molded case every dialog is (`.confirm-dialog`, globals.css 3584-3632 + material layer
 * 9032-9039): `var(--graphite)`, `1px var(--key-side)` edge, `--radius-lg`, and the skin's
 * `--edge-highlight` + `--shadow-modal` lists. Width `min(24rem, 100vw - 1.5rem)`. Studio
 * (studio.css 504-547): borderless, 16px, its literal soft shadow, `min(440px, 100vw - 32px)`.
 * Header: 1.05rem/650 white title (Studio 22px/700). Footer: right-aligned keys over a `--line`
 * rule. This is the inline surface; [TetherDialog] hosts it in a window.
 */
@Composable
fun TetherDialogSurface(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: (@Composable RowScope.() -> Unit)? = null,
    scrollable: Boolean = true,
    /** ta-28i: a title that carries server text drawn by a SafeText rule (wins over [title]). */
    styledTitle: AnnotatedString? = null,
    /** W34: the card's widest width (default [DEFAULT_DIALOG_WIDTH], the whole family's); only the Hand over dialog widens it. */
    width: Dp = DEFAULT_DIALOG_WIDTH,
    /** W34: lays the footer keys out itself (the Hand over dialog stacks them on a phone); null = the right-aligned row. */
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
    /** s3j7-1: extra modifiers on the title line (the passkey offer focuses it on open, as the web focuses its heading). */
    titleModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    // ta-5tb: the dialog's title is its pane title, so a screen reader announces the window by name.
    val paneName = styledTitle?.text ?: title
    BoxWithConstraints(if (paneName != null) modifier.semantics { paneTitle = paneName } else modifier) {
        val cardWidth = minOf(width, maxWidth - 32.dp)
        Column(
            Modifier
                .width(cardWidth)
                .dialogCase(t),
        ) {
            Column(
                Modifier
                    .then(if (scrollable) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier)
                    .padding(
                        start = 28.dp,
                        end = 28.dp,
                        top = 28.dp,
                        bottom = 28.dp,
                    ),
            ) {
                if (title != null || styledTitle != null) {
                    Text(
                        text = styledTitle ?: AnnotatedString(title.orEmpty()),
                        color = t.white,
                        style = type.body.copy(fontSize = 22.sp, fontWeight = FontWeight(700), letterSpacing = (-0.025).em, lineHeight = 1.3.em),
                        modifier = Modifier
                            .semantics { heading() }
                            .then(titleModifier)
                            .padding(bottom = 12.dp),
                    )
                }
                content()
            }
            if (footerContent != null) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 18.dp), content = footerContent)
            } else if (footer != null) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = footer,
                )
            }
        }
    }
}

/** Dialog body copy (`.confirm-dialog p`: 0.8rem muted, 1.55; Studio 14px, 1.65). */
@Composable
fun TetherDialogText(text: String, modifier: Modifier = Modifier) = TetherDialogText(AnnotatedString(text), modifier)

/** ta-28i: dialog body copy that carries server text drawn by a SafeText rule. */
@Composable
fun TetherDialogText(text: AnnotatedString, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Text(
        text,
        color = t.muted,
        style = type.body.copy(fontSize = 14.sp, lineHeight = 1.65.em),
        modifier = modifier,
    )
}

/**
 * A modal dialog: the skin's scrim, then [TetherDialogSurface] rising in with `dialog-in`
 * (`opacity 0, translateY(0.5rem) scale(0.99)` → rest over `--duration` `--ease-out`, globals.css
 * 3869/3595). Reduced motion: it simply appears.
 */
@Composable
fun TetherDialog(
    onDismiss: () -> Unit,
    title: String? = null,
    footer: (@Composable RowScope.() -> Unit)? = null,
    width: Dp = DEFAULT_DIALOG_WIDTH,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
    /**
     * True (every dialog's default): a tap on the scrim dismisses. False: the web `<dialog>` whose backdrop does not
     * close it (the credential dialog: a stray tap must not drop typed secrets); Back still dismisses.
     */
    dismissOnScrimTap: Boolean = true,
    /** s3j7-1: passed to [TetherDialogSurface]'s title line. */
    titleModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTetherTokens.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        NoWindowDim()
        ModalScrim(if (dismissOnScrimTap) onDismiss else null, dialogScrim(t), insets = true) {
            val progress = rememberEnterProgress()
            TetherDialogSurface(
                title = title,
                footer = footer,
                width = width,
                footerContent = footerContent,
                titleModifier = titleModifier,
                content = content,
                modifier = Modifier
                    // ta-5tb: a pointer-only tap swallower, not `clickable` (which merged the whole dialog into one button).
                    .swallowTaps()
                    .graphicsLayer {
                        val p = progress.value
                        alpha = p
                        translationY = (1f - p) * 8.dp.toPx()
                        scaleX = 0.99f + 0.01f * p
                        scaleY = 0.99f + 0.01f * p
                    },
            )
        }
    }
}

/**
 * A card hung under the top bar over the scrim (the web's phone update window: `<dialog>` at `inset: calc(3.375rem + 0.5rem) 0.625rem auto`,
 * `::backdrop var(--scrim)`, update-badge.module.css:550-558). The card draws its own head, body and foot: no padding and no footer rule here.
 * [top] is the card's distance under the status bar, [side] its inset from either edge; the card is as tall as its content up to the screen.
 */
@Composable
fun TetherTopCardDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    top: Dp = 62.dp,
    side: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTetherTokens.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        NoWindowDim()
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(dialogScrim(t))
                .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
                .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.systemBars)),
        ) {
            val progress = rememberEnterProgress()
            Column(
                Modifier
                    .padding(top = top, start = side, end = side)
                    .fillMaxWidth()
                    .heightIn(max = (maxHeight - top - 10.dp).coerceAtLeast(120.dp))
                    .then(modifier)
                    .swallowTaps()
                    .graphicsLayer {
                        val p = progress.value
                        alpha = p
                        translationY = (p - 1f) * 4.dp.toPx()
                    }
                    .dialogCase(t),
                content = content,
            )
        }
    }
}

/** Our scrim replaces the platform's black window dim, so the backdrop is the skin's colour. */
@Composable
internal fun NoWindowDim() {
    val view = LocalView.current
    SideEffect { (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f) }
}

@Composable
internal fun ModalScrim(onDismiss: (() -> Unit)?, color: Color, alignment: Alignment = Alignment.Center, insets: Boolean = false, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(color)
            // ta-5tb/ta-6gw: a pointer-only tap-to-dismiss, not `clickable` (its mergeDescendants would fold the
            // whole dialog or sheet above the scrim back into one node). The window's back press still dismisses.
            .pointerInput(onDismiss) { detectTapGestures { onDismiss?.invoke() } },
        contentAlignment = alignment,
    ) {
        if (insets) {
            // The card fits the space above the keyboard and between the system bars (the web `<dialog>` is centred in
            // the visible viewport): the surface is height-bounded, so its body scrolls and the footer stays pinned.
            Box(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.ime.union(WindowInsets.systemBars)).padding(vertical = 16.dp),
                contentAlignment = alignment,
            ) { content() }
        } else {
            content()
        }
    }
}

/** 0 → 1 over `--duration` with `--ease-out`; 1 at once under reduced motion. */
@Composable
internal fun rememberEnterProgress(): Animatable<Float, *> {
    val t = LocalTetherTokens.current
    val reduced = LocalReducedMotion.current
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(reduced) {
        if (!reduced) progress.animateTo(1f, tween(t.css.duration, easing = t.css.easeOut.toEasing()))
    }
    return progress
}
