package com.tether.app.ui.statusline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.components.focusRing
import com.tether.app.ui.theme.CssLineHeight
import com.tether.app.ui.theme.CssShadow
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherDimens
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.TetherTypography

/**
 * ENTRY POINT — the live context gauge (components/context-gauge.tsx): a 270° speedometer arc
 * opening at the bottom; the faint track is the whole window, the filled arc (the needle) is
 * `contextPercent`, in `--violet`, `--warning` from 75%, `--danger` from 90%. The reading always
 * travels as text: the button's TalkBack label is `contextReading().detail`
 * ("Context 45% full · 123K of 1M tokens"), else [title], else "Session telemetry". The two pill forms
 * put their printed label first, `<label> · <text>`, when it has a letter or a digit (context-gauge.tsx:42-44).
 *
 * Where the web places it (workspace-header.tsx:122-128): in `.workspace-actions`, right after the
 * dial, before the `…` Session-links key. It is the **telemetry drawer's handle** on narrow
 * layouts: tap opens the telemetry sheet ("Session details"), tap again collapses it; [pressed]
 * mirrors the sheet's open state (`aria-pressed`). Its label "Telemetry" is hidden below 48rem
 * (globals.css 1966-1970) and printed from 48rem (4117-4121) — pass [showLabel]. On wide layouts
 * with an inspector column the same key is a quiet indicator.
 *
 * Material (`.telemetry-button.context-gauge`, globals.css 1930-1986, 8975-8990, 11194-11195): 44dp
 * minimum, `--radius-key`, transparent at rest in `--muted`; held down it seats as a pressed key
 * (`--key-face-deep`, `--bevel-pressed`, `--shadow-key-pressed`, `--press-travel`); open, it takes
 * the `--violet-wash` plate and `--violet` legend (open = selected, so violet is right). Studio
 * flattens every header-rail control (studio.css 362-366, specificity (0,3,1) beats both), so
 * there the only visible open cue is the violet label. `:hover` is not modelled (touch).
 */
/** The ctx key's drawn height: `min-height: 2rem` (studio.css:1930). */
internal val CtxKeyHeight = 32.dp

@Composable
fun ContextGauge(
    metrics: TelemetryMetrics?,
    modifier: Modifier = Modifier,
    label: String = tr("Telemetry"),
    showLabel: Boolean = false,
    /** The drawer's open state; null where the gauge is not a drawer handle (tooltip-only). */
    pressed: Boolean? = null,
    onClick: (() -> Unit)? = null,
    title: String? = null,
    interactionSource: MutableInteractionSource? = null,
    env: () -> ReadingEnv = ReadingEnv::current,
    /**
     * T13.2 r2 (SYNC_DESIGN §4.2): the words qualifying a reading from a copy that is not live
     * ("Saved copy · updated 12 min ago"); null while live. The needle turns neutral and TalkBack
     * hears the qualifier after the reading, so a saved copy's gauge never reads as now.
     */
    stale: String? = null,
    /**
     * The phone session bar's pill (topbar.module.css 561-574, dashboard.tsx gauge label): a bordered `--bg-raised` box,
     * 44dp, ring + the percent ("45%", or "—") in mono 0.8125rem / 600 `--accent` (no ring when nothing is reported).
     */
    pill: Boolean = false,
    /**
     * The tablet header's ctx pill (studio.css:1935-1941, workspace-header.tsx:77 + 161-167, context-gauge.tsx:55-82): a
     * `--line-strong` hairline key, mono 0.72rem / 650 `--muted`, padding 0 0.625rem, printing "NN% ctx" (or the wordless
     * "— ctx" with no ring when no context is reported). [showLabel] false is the width step that drops the word (the
     * container query's `padding: 0` + clipped span, studio.css:1952-1961): the gauge stays the handle. Open
     * (`aria-pressed`): `--accent-border` hairline, `--accent-soft` plate, `--accent` ink and an inset 1px `--accent-border` ring.
     */
    ctxPill: Boolean = false,
) {
    val t = LocalTetherTokens.current
    val type = LocalTetherTypography.current
    val reading = remember(metrics, title) { gaugeReading(metrics, env(), title) }
    val interaction = interactionSource ?: remember { MutableInteractionSource() }
    val held by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val open = pressed == true
    val shape = RoundedCornerShape(if (pill) t.radiusMd else t.radiusKey)
    val ctx = ctxPill && !pill
    val active = held && onClick != null

    val face = when {
        pill -> t.css.bgRaised
        ctx && open -> t.css.accentSoft
        else -> Color.Transparent
    }
    val shadows = emptyList<CssShadow>()
    val legend = when {
        pill -> t.css.accent
        ctx -> if (open) t.css.accent else t.muted
        else -> if (open) t.violet else t.muted
    }
    val border = when {
        pill -> com.tether.app.ui.components.CssBorder(1.dp, t.css.borderControl)
        ctx -> com.tether.app.ui.components.CssBorder(1.dp, if (open) t.css.accentBorder else t.css.lineStrong)
        else -> null
    }
    val ringColor = t.css.accentBorder
    val ringRadius = t.radiusKey

    val interactive = when {
        onClick == null -> Modifier
        pressed != null -> Modifier.toggleable(value = pressed, interactionSource = interaction, indication = null, role = Role.Button) { onClick() }
        else -> Modifier.clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
    }

    // The printed label of the two pill forms (dashboard.tsx:2422, workspace-header.tsx:77). The older form has no production caller.
    val printed = when {
        pill -> reading.percent?.let { "$it%" } ?: "—"
        ctx -> tr("{percent} ctx", "percent" to (reading.percent?.let { "$it%" } ?: "—"))
        else -> null
    }
    // context-gauge.tsx:42-44: a label with words stays in the name, printed or not (the wordless step clips it only); a bare dash does not.
    val name = if (printed != null && printed.any { it.isLetterOrDigit() }) "$printed · ${reading.text}" else reading.text
    val semanticsMod = Modifier.semantics {
        contentDescription = if (stale == null) name else "$name, $stale"
        if (pressed != null) stateDescription = if (pressed) tr("Pressed") else tr("Not pressed")
    }
    val ringMod = if (ctx && open) {
        // `box-shadow: inset 0 0 0 1px var(--accent-border)`: the pressed mark that is not colour alone.
        Modifier.drawWithContent {
            drawContent()
            val inset = 1.5.dp.toPx()
            drawRoundRect(
                ringColor,
                topLeft = Offset(inset, inset),
                size = Size(size.width - 2 * inset, size.height - 2 * inset),
                cornerRadius = CornerRadius(maxOf(0f, ringRadius.toPx() - inset)),
                style = Stroke(1.dp.toPx()),
            )
        }
    } else Modifier
    // UA `button` padding (1px 6px): the web's reset sets font/colour only.
    val padMod = Modifier.padding(horizontal = if (pill) 11.2.dp else if (ctx) (if (showLabel) 10.dp else 0.dp) else 6.dp, vertical = if (ctx) 0.dp else 1.dp)
    // The ctx key is `min-height: 2rem` (studio.css:1930) centred in the 44 dp band: the 44 dp touch target is the
    // outer box, the surface, border and open ring are drawn on a 32 dp inner box (CtxKeyHeight).
    val rowMod = if (ctx) {
        Modifier.focusRing(focused, shape, t.violet).height(CtxKeyHeight).defaultMinSize(minWidth = TetherDimens.touchTargetDp)
            .cssSurface(shape, face, border, shadows = shadows).then(ringMod).then(padMod)
    } else {
        Modifier.focusRing(focused, shape, t.violet).cssSurface(shape, face, border, shadows = shadows).then(ringMod)
            .then(interactive).then(semanticsMod)
            .defaultMinSize(minWidth = TetherDimens.touchTargetDp, minHeight = TetherDimens.touchTargetDp).then(padMod)
    }
    val spacing = Arrangement.spacedBy(if (pill) 6.4.dp else t.css.spaceSm, Alignment.CenterHorizontally)
    val content: @Composable RowScope.() -> Unit = {
        // context-gauge.tsx: no reading, no ring at all (an empty track reads as a dead gauge).
        if (!(pill || ctx) || reading.percent != null) GaugeDial(reading, t, Modifier.size(GaugeGlyphSize), stale = stale != null)
        if (pill) {
            Text(
                printed.orEmpty(),
                style = TextStyle(
                    fontFamily = type.mono,
                    fontSize = (0.8125f * TetherTypography.SP_PER_REM).sp,
                    fontWeight = FontWeight(600),
                    fontFeatureSettings = "tnum",
                    lineHeightStyle = CssLineHeight,
                ),
                color = legend,
                maxLines = 1,
                softWrap = false,
            )
        } else if (showLabel) {
            Text(
                printed ?: label,
                style = TextStyle(
                    fontFamily = if (ctx) type.mono else type.ui,
                    fontSize = ((if (ctx) 0.72f else 0.74f) * TetherTypography.SP_PER_REM).sp,
                    fontWeight = FontWeight(if (ctx) 650 else 400),
                    lineHeightStyle = CssLineHeight,
                ),
                color = legend,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
    if (ctx) {
        Box(
            modifier.then(interactive).then(semanticsMod)
                .defaultMinSize(minWidth = TetherDimens.touchTargetDp, minHeight = TetherDimens.touchTargetDp),
            contentAlignment = Alignment.Center,
        ) { Row(rowMod, horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically, content = content) }
    } else {
        Row(modifier.then(rowMod), horizontalArrangement = spacing, verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/**
 * The 24-unit SVG at 18dp (context-gauge.tsx:17-24, 56-82): r = 9, stroke 2.75 with round caps,
 * the dash starting at 135° (bottom-left) and sweeping clockwise through the top. The track is
 * `--slate`; the needle is drawn only for a reading above 0.
 */
@Composable
private fun GaugeDial(reading: GaugeReading, t: TetherTokens, modifier: Modifier, stale: Boolean = false) {
    val needle = when {
        // T13.2 r2: a saved copy's reading is neutral ink (stale is neither focus nor an alarm).
        stale -> t.faint
        else -> when (reading.tone) {
        UsageTone.None -> t.violet
        UsageTone.High -> t.warning
        UsageTone.Critical -> t.danger
        }
    }
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        val radius = 9f * unit
        val stroke = Stroke(width = 2.75f * unit, cap = StrokeCap.Round)
        val topLeft = Offset(12f * unit - radius, 12f * unit - radius)
        val box = Size(radius * 2, radius * 2)
        drawArc(t.slate, startAngle = 135f, sweepAngle = 270f, useCenter = false, topLeft = topLeft, size = box, style = stroke)
        if (reading.showsNeedle) {
            drawArc(needle, startAngle = 135f, sweepAngle = 270f * reading.fillFraction, useCenter = false, topLeft = topLeft, size = box, style = stroke)
        }
        // tth-9dct `.context-gauge-mark`: a short butt-capped `--white` dash across the arc, 2 units long and 4.5 wide,
        // centred where the auto-compact window ends and kept inside the arc.
        reading.mark?.let { mark ->
            val sweep = (2f / 9f) * (180f / Math.PI.toFloat())
            val from = (270f * (mark / 100.0).toFloat() - sweep / 2).coerceIn(0f, 270f - sweep)
            drawArc(t.white, startAngle = 135f + from, sweepAngle = sweep, useCenter = false, topLeft = topLeft, size = box, style = Stroke(width = 4.5f * unit, cap = StrokeCap.Butt))
        }
    }
}

private val GaugeGlyphSize = 18.dp
