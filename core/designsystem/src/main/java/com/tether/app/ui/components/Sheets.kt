package com.tether.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.CssShadow
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.liquidGlassSurface

/** Which sheet header [TetherSheetSurface] draws: the attach-style one (default) or the session settings sheet's (studio.css:742-747, 1044-1056). */
enum class SheetHeader { Attach, Settings }

/**
 * The session settings sheet's search (`.settings-sheet-search`, studio.css:1046-1047 + globals.css:7289-7298): 48dp tall, 8dp radius,
 * `mineral` face, a 1dp `line` edge, 8/12dp padding, a 13dp `faint` Search glyph, a 16sp input.
 */
@Composable
fun SheetSearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, label: String, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .cssSurface(RoundedCornerShape(t.css.rMd), t.css.mineral, CssBorder(1.dp, t.css.line))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(TetherIcons.Search, contentDescription = null, tint = t.css.faint, modifier = Modifier.size(13.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = type.body.copy(fontSize = 16.sp, color = t.ink),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(t.violet),
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = 28.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, style = type.body.copy(fontSize = 16.sp), color = t.faint, maxLines = 1)
                    inner()
                }
            },
        )
    }
}

/**
 * The action sheet (`.attach-sheet`, globals.css 7161-7240 + phone rules 8518-8545): on a phone
 * ([TetherLayoutClass.Phone], the web below 48rem)
 * a true bottom sheet — edge to edge, `--radius-lg` top corners only, a `1px var(--line-strong)`
 * top edge, a 2.25rem × 0.25rem `--line-strong` drag handle, `max-height: 80dvh`; from 48rem a
 * centred `min(22rem, 100vw - 1.5rem)` card with every edge. Both: `var(--graphite)`,
 * `--edge-highlight` + `--shadow-modal`, header 1.05rem/650 white over a `--line` rule. Studio
 * restyles no part of this surface beyond its tokens. This is the inline surface; [TetherSheet]
 * hosts it in a window.
 */
@Composable
fun TetherSheetSurface(
    title: String,
    modifier: Modifier = Modifier,
    docked: Boolean = currentLayoutClass() == TetherLayoutClass.Phone,
    onClose: (() -> Unit)? = null,
    /** T7.2: a leading back key (`.settings-sheet-back`, "Back to …"); null = none. */
    onBack: (() -> Unit)? = null,
    backLabel: String = "Back",
    /** ta-a5jl: a leading glyph before the title (16 dp, muted); null = none (every existing sheet). */
    icon: ImageVector? = null,
    /** ta-a5jl: the card's width off the phone class (clamped to the window less 24 dp); the default is the attach sheet's. */
    cardWidth: Dp = 352.dp,
    /** R7: the session settings sheet's header (22dp padding, 22/700 title, 16/12dp gaps, 18dp keys, 16dp body). Default = every other sheet. */
    header: SheetHeader = SheetHeader.Attach,
    /** R7: under the title row, inside the header (the settings search). */
    headerExtra: (@Composable () -> Unit)? = null,
    /** R7: the rule under the header; the settings sheet shows it on its Root view with no search typed only. */
    showDivider: Boolean = true,
    /** R7: the body has no padding (the Model view: rows edge to edge). */
    bodyFlush: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val settings = header == SheetHeader.Settings
    val r = if (settings) 16.dp else t.radiusLg
    val shape = if (docked) RoundedCornerShape(topStart = r, topEnd = r) else RoundedCornerShape(r)
    val shadows: List<CssShadow> = t.css.shadowModal
    // ta-6gw: the sheet's title is its pane title.
    BoxWithConstraints(modifier.semantics { paneTitle = title }) {
        val boxWidth = if (docked) maxWidth else minOf(cardWidth, maxWidth - if (settings) 32.dp else 24.dp)
        Column(
            Modifier
                .width(boxWidth)
                .heightIn(max = if (docked) maxHeight * 0.8f else maxHeight - 24.dp)
                .liquidGlassSurface(
                    shape = shape,
                    elevated = true,
                    overlay = true,
                    refractBackdrop = false,
                )
                .then(if (docked) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier),
        ) {
            if (docked) {
                Box(
                    Modifier
                        .padding(top = t.css.spaceSm)
                        .align(Alignment.CenterHorizontally)
                        .size(width = 36.dp, height = 4.dp)
                        .background(t.lineStrong, RoundedCornerShape(percent = 50))
                        .clearAndSetSemantics { },
                )
            }
            if (settings) {
                Column(Modifier.fillMaxWidth().padding(22.dp).testTag("sheet-header"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (onBack != null) {
                            TetherKey(
                                onClick = onBack, classes = KeyClasses.IconButton, icon = TetherIcons.ChevronLeft, iconSize = 18.dp, contentDescription = backLabel,
                                modifier = Modifier.layout { m, c ->
                                    val p = m.measure(c)
                                    val pull = 4.dp.roundToPx()
                                    layout(p.width - pull, p.height) { p.place(-pull, 0) }
                                },
                            )
                        }
                        Text(
                            title,
                            color = t.white,
                            style = type.body.copy(fontSize = 22.sp, fontWeight = FontWeight(700), letterSpacing = (-0.025).em, lineHeight = 1.3.em),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).semantics { heading() },
                        )
                        if (onClose != null) {
                            TetherKey(onClick = onClose, classes = KeyClasses.IconButton, icon = TetherIcons.X, iconSize = 18.dp, contentDescription = "Close")
                        }
                    }
                    headerExtra?.invoke()
                }
                if (showDivider) Box(Modifier.fillMaxWidth().height(1.dp).background(t.line).testTag("sheet-divider"))
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = t.css.spaceLg, vertical = if (docked) t.css.spaceMd else t.css.spaceLg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(t.css.spaceSm),
                ) {
                    if (onBack != null) {
                        TetherKey(onClick = onBack, classes = KeyClasses.IconButton, icon = TetherIcons.ChevronLeft, iconSize = 18.dp, contentDescription = backLabel)
                    }
                    if (icon != null) Icon(icon, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp).testTag("sheet-icon"))
                    Text(
                        title,
                        color = t.white,
                        style = type.body.copy(fontSize = 16.8.sp, fontWeight = FontWeight(650), letterSpacing = (-0.02).em),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    if (onClose != null) {
                        TetherKey(onClick = onClose, classes = KeyClasses.IconButton, icon = TetherIcons.X, iconSize = 16.dp, contentDescription = "Close")
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
            }
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(if (settings) (if (bodyFlush) 0.dp else 16.dp) else t.css.spaceSm),
                verticalArrangement = if (settings && !bodyFlush) Arrangement.spacedBy(8.dp) else Arrangement.Top,
                content = content,
            )
        }
    }
}

/**
 * One sheet row (`.attach-sheet-row`, globals.css 7207-7233): ≥44px, `--radius-md`, a muted
 * leading glyph, 0.86rem ink; pressed = `--graphite-raised`; keyboard focus adds the
 * `inset 0 0 0 1px var(--violet-strong)` ring (violet = focus).
 */
@Composable
fun TetherSheetRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(t.radiusMd)
    val lit = (pressed || focused) && enabled
    Row(
        modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = label }
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .cssSurface(
                shape,
                if (lit) t.graphiteRaised else Color.Transparent,
                shadows = if (focused) listOf(CssShadow(true, 0.dp, 0.dp, 0.dp, 1.dp, t.violetStrong)) else emptyList(),
            )
            .padding(horizontal = t.css.spaceMd, vertical = t.css.spaceSm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(t.css.spaceMd),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = t.muted, modifier = Modifier.size(16.dp).testTag("sheet-icon"))
        Text(label, color = t.ink, style = type.body.copy(fontSize = 13.76.sp), modifier = Modifier.clearAndSetSemantics { })
    }
}

/**
 * A modal action sheet: docks to the bottom on a phone (sliding up, `attach-sheet-up`), a centred
 * card from 48rem (`dialog-in`), over the skin's scrim. Reduced motion: no slide.
 */
@Composable
fun TetherSheet(
    onDismiss: () -> Unit,
    title: String,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Back",
    icon: ImageVector? = null,
    cardWidth: Dp = 352.dp,
    header: SheetHeader = SheetHeader.Attach,
    headerExtra: (@Composable () -> Unit)? = null,
    showDivider: Boolean = true,
    bodyFlush: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTetherTokens.current
    val docked = currentLayoutClass() == TetherLayoutClass.Phone
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        NoWindowDim()
        ModalScrim(onDismiss, dialogScrim(t), if (docked) Alignment.BottomCenter else Alignment.Center) {
            val progress = rememberEnterProgress()
            TetherSheetSurface(
                title = title,
                docked = docked,
                onClose = onDismiss,
                onBack = onBack,
                backLabel = backLabel,
                icon = icon,
                cardWidth = cardWidth,
                header = header,
                headerExtra = headerExtra,
                showDivider = showDivider,
                bodyFlush = bodyFlush,
                content = content,
                modifier = Modifier
                    // ta-6gw: a pointer-only tap swallower, not `clickable` (which merged title, hints and keys into one node).
                    .swallowTaps()
                    .graphicsLayer {
                        val p = progress.value
                        if (docked) {
                            translationY = (1f - p) * size.height
                        } else {
                            alpha = p
                            translationY = (1f - p) * 8.dp.toPx()
                        }
                    },
            )
        }
    }
}
