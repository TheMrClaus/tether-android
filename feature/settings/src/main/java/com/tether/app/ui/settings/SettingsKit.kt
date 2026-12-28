package com.tether.app.ui.settings

import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.theme.VisualStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.DisabledOpacity
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.softShadow
import com.tether.app.ui.icons.TetherIcons
import com.tether.app.ui.theme.CssLineHeight
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import kotlin.math.roundToInt

// The dialog's shared parts (globals.css 3039-3092 under the Studio finish, studio.css 556-637):
// a section's heading and caption, the `.settings-row` (title over caption, a control beside it),
// the `.settings-toggle` switch, the `.theme-choice` radio row and the `.settings-tip`. The later
// slices build their rows from these.

/** A text role at [sizeSp] with the web's centred CSS line box. */
internal fun settingsText(
    family: FontFamily,
    sizeSp: Float,
    weight: Int,
    lineHeight: Float? = null,
    trackingEm: Float = 0f,
): TextStyle = TextStyle(
    fontFamily = family,
    fontSize = sizeSp.sp,
    fontWeight = FontWeight(weight),
    letterSpacing = if (trackingEm == 0f) TextUnit.Unspecified else trackingEm.em,
    lineHeight = lineHeight?.em ?: TextUnit.Unspecified,
    lineHeightStyle = CssLineHeight,
)

/**
 * `.settings-body section`: 28dp padding (24 × 20 on a phone, studio.css 970), an `<h3>` (16/700,
 * -0.015em) and its `<p>` caption (13 muted, 1.65; 7dp above, 20 below). [last]: no rule under it
 * (`section:last-child { border-bottom: 0 }`).
 */
@Composable
internal fun SettingsSection(
    title: String,
    caption: AnnotatedString?,
    narrow: Boolean,
    modifier: Modifier = Modifier,
    last: Boolean = false,
    /** ta-0ssx: false when the content ends in its own bottom margin that is the whole gap to the next rule. */
    endPadding: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val vertical = if (narrow) 24.dp else 28.dp
    Column(modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = if (narrow) 20.dp else 28.dp)
                .padding(top = vertical, bottom = if (endPadding) vertical else 0.dp),
        ) {
            // No title: the page above has already said what this is.
            if (title.isNotEmpty()) Text(
                title,
                color = t.white,
                style = settingsText(type.ui, 16f, 700, trackingEm = -0.015f),
                modifier = Modifier.semantics { heading() },
            )
            if (title.isNotEmpty() && caption != null) {
                Text(
                    caption,
                    color = t.muted,
                    style = settingsText(type.ui, 13f, 400, lineHeight = 1.65f),
                    modifier = Modifier.padding(top = 7.dp, bottom = 20.dp),
                )
            } else if (title.isNotEmpty()) {
                Box(Modifier.height(20.dp))
            }
            content()
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(t.line))
    }
}

/**
 * `.settings-row` title (`strong`, 14/650, 1.5) and caption (`small`, 12 muted, 1.6). [locked]
 * (ta-t7l): the `.settings-env-badge` Lock glyph after the title, named "Set by environment"
 * (settings-dialog.tsx:144), for a value an environment variable forces.
 */
@Composable
internal fun SettingsRowText(
    title: String,
    caption: AnnotatedString?,
    modifier: Modifier = Modifier,
    tip: String? = null,
    titleColor: Color = LocalTetherTokens.current.ink,
    locked: Boolean = false,
    /** v144: a status pill after the tip (`.passkey-tag`); with one the title line wraps, the pill dropping under at large font. */
    tag: String? = null,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    var tipOpen by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val titleLine: @Composable () -> Unit = {
            Text(title, color = titleColor, style = settingsText(type.ui, 14f, 650, lineHeight = 1.5f))
            if (locked) {
                Icon(
                    TetherIcons.Lock,
                    contentDescription = ENV_LOCK_LABEL,
                    tint = t.muted,
                    modifier = Modifier.testTag(SettingsTags.EnvLock).padding(start = 5.dp).size(12.dp),
                )
            }
            if (tip != null) SettingsTip(tip, open = tipOpen, onToggle = { tipOpen = !tipOpen })
            if (tag != null) SettingsStatusTag(tag)
        }
        if (tag != null) {
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) { titleLine() }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) { titleLine() }
        }
        if (caption != null) {
            Text(caption, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f))
        }
        if (tip != null && tipOpen) {
            // `.settings-tip-bubble` (studio.css 622): 12dp/14dp padding, 8dp radius, the case's
            // graphite with a soft lift, 12sp. Shown in the row rather than floating over it.
            Text(
                tip,
                color = t.ink,
                style = settingsText(type.ui, 12f, 400, lineHeight = 1.5f),
                modifier = Modifier
                    .testTag(SettingsTags.TipBubble)
                    .padding(top = 4.dp)
                    .cssSurface(RoundedCornerShape(8.dp), t.graphite, null, listOf(softShadow(6.dp, 28.dp, Color(16, 30, 58).copy(alpha = 0.2f))))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            )
        }
    }
}

/**
 * `.passkey-tag` as Studio draws it (globals.css:8938, studio.css:638): a fully rounded `mineral` pill, no border, `faint`
 * ink, 11sp / 620, tracking 0.04em, UPPERCASE drawn, 4 x 8dp, 8dp after what precedes it. Its accessible text is the
 * original case, as a key legend's is.
 */
@Composable
internal fun SettingsStatusTag(text: String, modifier: Modifier = Modifier) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    Text(
        text.uppercase(),
        color = t.faint,
        style = settingsText(type.ui, 11f, 620, lineHeight = 1.4f, trackingEm = 0.04f),
        modifier = modifier
            .testTag(SettingsTags.StatusTag)
            .padding(start = 8.dp)
            .cssSurface(CircleShape, t.mineral, null, emptyList())
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clearAndSetSemantics { this.text = AnnotatedString(text) },
    )
}

/**
 * `.settings-tip` (settings-dialog.tsx:91-108): the 11dp Info glyph after a row's title. The web
 * shows its bubble on hover or focus; a tap here opens and closes it. Its accessible name is the
 * tip itself (the web's `aria-label={text}`). Compose extends the glyph's hit area to the 48dp
 * minimum touch target, so the small glyph still takes a full-size touch.
 */
@Composable
internal fun SettingsTip(text: String, open: Boolean, onToggle: () -> Unit) {
    val t = LocalTetherTokens.current
    Box(
        Modifier
            .padding(start = 6.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = text
                role = Role.Button
                onClick(label = if (open) tr("Hide tip") else tr("Show tip")) { onToggle(); true }
            }
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onToggle)
            .size(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(TetherIcons.Info, contentDescription = null, tint = if (open) t.ink else t.muted, modifier = Modifier.size(11.dp))
    }
}

/** The rule above every `.settings-row` (`border-top: 1px solid var(--line)`). */
@Composable
internal fun RowRule() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalTetherTokens.current.line).testTag(RowRuleTag))
}

/** Lets a test count the rules drawn inside a section (the sign-in status lines draw none). */
internal const val RowRuleTag = "settings-row-rule"


/**
 * Which web row class a [SettingsRow] is (globals.css 3217-3226 and studio.css 957-987 treat them apart):
 * [Plain] `.settings-row`, [Server] `.settings-server-row` (it also stacks its control at 561-640, studio.css 975),
 * [Device] `.settings-row.settings-device` (its keys wrap under the text only when text and keys do not fit,
 * studio.css 985) and [Field] (a row that is a stacked field at every width).
 */
internal enum class RowKind { Plain, Server, Device, Field }

/**
 * globals.css 3217 / 8729 / 8785 `(max-width: 35rem)`: true at 560 dp and under (REM based, unlike the 640px switch
 * that [settingsLayout] reads). Provided once by SettingsFrame; a settings part composed outside it fails loudly
 * instead of drawing the 561-640 layout at a phone width.
 */
internal val LocalSettingsRowsStack = staticCompositionLocalOf<Boolean> {
    error("LocalSettingsRowsStack: a settings part was composed outside SettingsFrame")
}

/**
 * `max-width: <fraction>` of the width the parent offers (CSS resolves a percentage max-width against the flex
 * container's content width): the child is measured against at most that share, never forced to it.
 */
internal fun Modifier.maxWidthFraction(fraction: Float): Modifier = layout { measurable, constraints ->
    val cap = if (constraints.hasBoundedWidth) (constraints.maxWidth * fraction).roundToInt() else constraints.maxWidth
    val placeable = measurable.measure(constraints.copy(minWidth = minOf(constraints.minWidth, cap), maxWidth = cap))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/**
 * `.settings-row`: at least 78dp, 17dp above and below, the text beside its control 24dp apart
 * (16 below 641). At 560 dp and under (globals.css 3221, the 35rem rule) the control drops under the text and fills
 * the row, unless [inline] (the `.settings-toggle` switch keeps its row, globals.css 3226). A [RowKind.Server] row
 * also stacks at 561-640 ([narrow], studio.css 975), its control at its own width, and a stacked server row (and a
 * field row) sits 12 under its text where the plain rows sit 16 (`.settings-server-row { gap: 12px }`, studio.css 975
 * over the plain 16 of 973); a [RowKind.Device] row there
 * wraps its keys under the text only when both do not fit (studio.css 985). [rule]: the rule above it (ta-dh1: an
 * engine card's first row has none, studio.css 645).
 */
@Composable
internal fun SettingsRow(
    narrow: Boolean,
    modifier: Modifier = Modifier,
    inline: Boolean = false,
    rule: Boolean = true,
    kind: RowKind = RowKind.Plain,
    text: @Composable (Modifier) -> Unit,
    control: (@Composable (Modifier) -> Unit)? = null,
) {
    val rows35 = LocalSettingsRowsStack.current
    val stacked = !inline && (rows35 || (kind == RowKind.Server && narrow) || kind == RowKind.Field)
    Column(Modifier.fillMaxWidth()) {
        if (rule) RowRule()
        if (stacked) {
            val fill = rows35 || kind == RowKind.Field
            Column(
                modifier.fillMaxWidth().heightIn(min = 78.dp).padding(vertical = 17.dp),
                verticalArrangement = Arrangement.spacedBy(if (narrow && (kind == RowKind.Server || kind == RowKind.Field)) 12.dp else 16.dp),
            ) {
                text(Modifier.fillMaxWidth())
                control?.invoke(if (fill) Modifier.fillMaxWidth() else Modifier)
            }
        } else if (kind == RowKind.Device && narrow && control != null && !inline) {
            DeviceWrapRow(modifier.fillMaxWidth().heightIn(min = 78.dp).padding(vertical = 17.dp), text, control)
        } else {
            Row(
                modifier.fillMaxWidth().heightIn(min = 78.dp).padding(vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (narrow) 16.dp else 24.dp),
            ) {
                text(Modifier.weight(1f))
                control?.invoke(Modifier)
            }
        }
    }
}

private enum class DeviceSlot { Text, Keys }

/**
 * studio.css 985, `.settings-device { flex-wrap: wrap }` at 561-640: text and keys share a line (16 apart, the text
 * taking what the keys leave) while the text's unwrapped width, the gap and the keys fit the row; otherwise the keys
 * go on their own line at their own width, 16 under the text, starting at its left edge.
 */
@Composable
private fun DeviceWrapRow(modifier: Modifier, text: @Composable (Modifier) -> Unit, control: @Composable (Modifier) -> Unit) {
    Layout(
        content = {
            text(Modifier.layoutId(DeviceSlot.Text))
            control(Modifier.layoutId(DeviceSlot.Keys))
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val textM = measurables.first { it.layoutId == DeviceSlot.Text }
        val keysM = measurables.first { it.layoutId == DeviceSlot.Keys }
        val width = constraints.maxWidth
        val gap = 16.dp.roundToPx()
        val keys = keysM.measure(Constraints(maxWidth = width))
        val inline = textM.maxIntrinsicWidth(Constraints.Infinity) + gap + keys.width <= width
        if (inline) {
            val body = textM.measure(Constraints.fixedWidth((width - gap - keys.width).coerceAtLeast(0)).copy(minHeight = 0))
            val h = maxOf(body.height, keys.height, constraints.minHeight)
            layout(width, h) {
                body.place(0, (h - body.height) / 2)
                keys.place(width - keys.width, (h - keys.height) / 2)
            }
        } else {
            val body = textM.measure(Constraints.fixedWidth(width))
            val content = body.height + gap + keys.height
            val h = maxOf(content, constraints.minHeight)
            val top = (h - content) / 2
            layout(width, h) {
                body.place(0, top)
                keys.place(0, top + body.height + gap)
            }
        }
    }
}

/**
 * `.settings-toggle` (settings-dialog.tsx:2012): the whole row is the switch (`role="switch"`,
 * `aria-checked`); the track is [SettingsSwitchTrack], its
 * white knob sliding 16dp. State is announced, never colour alone.
 */
@Composable
internal fun SettingsToggleRow(
    title: String,
    caption: String,
    tip: String?,
    checked: Boolean,
    onToggle: () -> Unit,
    narrow: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    locked: Boolean = false,
) {
    SettingsRow(
        narrow = narrow,
        inline = true,
        modifier = modifier.alpha(if (enabled) 1f else DisabledOpacity).toggleable(
            value = checked,
            enabled = enabled,
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            role = Role.Switch,
            onValueChange = { onToggle() },
        ),
        text = { m -> SettingsRowText(title, AnnotatedString(caption), m, tip = tip, locked = locked) },
        control = { SettingsSwitchTrack(checked) },
    )
}

/**
 * `.engine-card { margin: 0 28px 20px }`, 20 at the sides below 641 (studio.css:931, 1405): the card's own inset, on top
 * of the padding of the section that holds it.
 */
internal fun Modifier.engineCardInset(narrow: Boolean): Modifier =
    padding(start = if (narrow) 20.dp else 28.dp, end = if (narrow) 20.dp else 28.dp, bottom = 20.dp)

/** Where a test finds the painted switch (it says nothing itself). */
internal const val SwitchTrackTag = "settings-switch-track"

/**
 * The switch's painted track and knob (decorative: the row carries the semantics), as Chrome draws `.settings-toggle > i`
 * at v0.2.40: a 40×24 track with an 8 corner (globals.css:8662) and an 18 knob with a 5.44 corner (:8697, no later
 * override); `::before` (:8669-8695) shades the half the knob rests on: a pressed shadow when off, `--accent` when on.
 * Its OFF legend shows only as the sliver left of the knob; ON is wholly under it. Liquid Glass adds the green glow
 * (liquid-glass.css:472); classic has none.
 */
@Composable
internal fun SettingsSwitchTrack(checked: Boolean) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val reduced = LocalReducedMotion.current
    val knob by animateDpAsState(
        if (checked) 16.dp else 0.dp,
        animationSpec = if (reduced) tween(0) else tween(t.css.durationFast, easing = t.css.easeOut.toEasing()),
        label = "settings-switch",
    )
    val shape = RoundedCornerShape(8.dp)
    val glow = if (checked && t.style != VisualStyle.Classic) listOf(softShadow(0.dp, 14.dp, t.css.toggleOnGlow)) else emptyList()
    Box(
        Modifier
            .testTag(SwitchTrackTag)
            .size(40.dp, 24.dp)
            .cssSurface(shape, if (checked) t.switchOn else t.lineStrong, null, glow)
            .clip(shape),
    ) {
        Box(
            Modifier
                .offset(x = if (checked) 20.dp else 0.dp)
                .size(20.dp, 24.dp)
                .cssSurface(
                    RoundedCornerShape(0.dp),
                    if (checked) t.accent else Color.Transparent,
                    null,
                    listOf(softShadow(2.dp, 3.dp, if (checked) t.pressShade else t.contact.copy(alpha = 0.2f), inset = true)),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (!checked) {
                Text(
                    "OFF",
                    color = t.muted,
                    // Sized in dp: the track does not grow with the font, so neither may its legend.
                    style = settingsText(type.mono, 8.32f, 750, trackingEm = 0.08f)
                        .copy(fontSize = with(LocalDensity.current) { 8.32.dp.toSp() }, fontStyle = FontStyle.Italic),
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    modifier = Modifier.wrapContentSize(unbounded = true).clearAndSetSemantics { },
                )
            }
        }
        Box(
            Modifier
                .offset { IntOffset((3.dp + knob).roundToPx(), 3.dp.roundToPx()) }
                .size(18.dp)
                .cssSurface(RoundedCornerShape(5.44.dp), Color.White, null, listOf(softShadow(1.dp, 3.dp, Color(16, 30, 58).copy(alpha = 0.14f)))),
        )
    }
}

/**
 * One option of the Appearance radiogroup as a card (runtime-desk-scaffold.module.css `.appearance-card`): the glyph, the
 * label over its hint, on `--bg-panel` with a 1px line; selected = accent-soft fill and a 2px accent outline (the web's
 * border plus its inset ring), never colour alone (the glyph turns accent and the card is a radio button, so TalkBack
 * announces "selected, n of m").
 */
@Composable
internal fun ThemeCard(
    icon: ImageVector,
    label: String,
    hint: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier
            .heightIn(min = 44.dp)
            .cssSurface(shape, if (selected) t.css.accentSoft else t.graphite, CssBorder(if (selected) 2.dp else 1.dp, if (selected) t.accent else t.line))
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) t.accent else t.muted, modifier = Modifier.size(17.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = t.white, style = settingsText(type.ui, 13.6f, 650, lineHeight = 1.4f))
            Text(hint, color = t.muted, style = settingsText(type.ui, 11.5f, 400, lineHeight = 1.45f))
        }
    }
}

/** sd.tsx:1042-1053: Up/Left = previous, Down/Right = next, wrapping; null for any other key. */
internal object SignInChoiceNav {
    fun target(count: Int, index: Int, key: androidx.compose.ui.input.key.Key): Int? = when (key) {
        androidx.compose.ui.input.key.Key.DirectionUp, androidx.compose.ui.input.key.Key.DirectionLeft -> (index - 1 + count) % count
        androidx.compose.ui.input.key.Key.DirectionDown, androidx.compose.ui.input.key.Key.DirectionRight -> (index + 1) % count
        else -> null
    }
}

/** Test tags of [SignInChoiceRows]. */
internal object SignInChoiceTags {
    fun tick(i: Int) = "signin-choice-tick-$i"
}

/**
 * The sign-in screen axis (sd.tsx:2644-2660 `ThemeAxis`, :1018-1058; studio.css:701, :780-783, :856-857, :1321): full-width rows
 * in one column, `42dp icon | copy | 16dp tick`, 16dp gap, 17/12dp padding, min-height 78dp, a 1dp line on top of every row,
 * 8dp radius, the selected row on the violet wash. A radio group; the arrow keys move the selection, wrapping.
 */
@Composable
internal fun SignInChoiceRows(
    count: Int,
    modifier: Modifier = Modifier,
    contentDescription: String = tr("Sign-in screen"),
    row: @Composable (index: Int) -> SignInChoiceSpec,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val shape = RoundedCornerShape(8.dp)
    val requesters = remember(count) { List(count) { androidx.compose.ui.focus.FocusRequester() } }
    Column(modifier.fillMaxWidth().selectableGroup().semantics { this.contentDescription = contentDescription }) {
        repeat(count) { i ->
            val spec = row(i)
            val source = remember { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 78.dp)
                    .clip(shape)
                    .background(if (spec.selected) t.css.accentSoft else if (pressed) t.css.surface2 else Color.Transparent)
                    .drawBehind { drawRect(t.line, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
                    .testTag(spec.tag)
                    .focusRequester(requesters[i])
                    .onKeyEvent { e ->
                        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onKeyEvent false
                        val to = SignInChoiceNav.target(count, i, e.key) ?: return@onKeyEvent false
                        requesters[to].requestFocus()
                        spec.onSelectAt(to)
                        true
                    }
                    // Focusable in touch mode too: the arrow keys (and the test's requestFocus) land on the row.
                    .focusable()
                    .selectable(selected = spec.selected, interactionSource = source, indication = null, role = Role.RadioButton, onClick = spec.onClick)
                    .padding(horizontal = 12.dp, vertical = 17.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(42.dp).height(28.dp), contentAlignment = Alignment.Center) {
                    Icon(spec.icon, contentDescription = null, tint = if (spec.selected) t.white else t.muted, modifier = Modifier.size(17.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(spec.label, color = if (spec.selected) t.white else t.ink, style = settingsText(type.ui, 14f, 650, lineHeight = 1.5f))
                    if (spec.hint.isNotEmpty()) Text(spec.hint, color = t.muted, style = settingsText(type.ui, 12f, 400, lineHeight = 1.6f))
                }
                Icon(
                    TetherIcons.Check,
                    contentDescription = null,
                    tint = t.violet,
                    modifier = Modifier.size(16.dp).alpha(if (spec.selected) 1f else 0f).testTag(SignInChoiceTags.tick(i)),
                )
            }
        }
    }
}

internal class SignInChoiceSpec(
    val tag: String,
    val icon: ImageVector,
    val label: String,
    val hint: String,
    val selected: Boolean,
    val onClick: () -> Unit,
    /** The arrow keys' target: selection follows focus. */
    val onSelectAt: (Int) -> Unit,
)

/** The cards of one Appearance axis: side by side, equal width; stacked only when the type is so large a card could not hold its words. */
@Composable
internal fun ThemeCards(modifier: Modifier = Modifier, count: Int, card: @Composable (Int, Modifier) -> Unit) {
    val stack = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.5f
    if (stack) {
        Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(count) { card(it, Modifier.fillMaxWidth()) }
        }
    } else {
        Row(modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Max).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(count) { card(it, Modifier.weight(1f).fillMaxHeight()) }
        }
    }
}

/** The env lock's accessible name (settings-dialog.tsx:144 `aria-label="Set by environment"`). */
internal val ENV_LOCK_LABEL: String get() = tr("Set by environment")
