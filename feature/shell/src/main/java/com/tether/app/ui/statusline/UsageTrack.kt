package com.tether.app.ui.statusline

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tether.app.protocol.i18n.tr
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.components.cssSurface
import com.tether.app.ui.theme.CssShadow
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherTokens

/** Where a usage track sits: its size and the material rules that apply there. */
enum class UsageTrackPlacement {
    /** `.statusline .usage-track`: 1.6rem × 0.3rem, no border, no shadow (globals.css 1853-1858, 11588). */
    Statusline,

    /** A full-width meter (`:root .usage-track`, globals.css 11579-11587): 0.4rem with a 1px edge. */
    Meter,

    /**
     * ta-coik.10: the telemetry panel's ink meter (`.inspector.ti .ti-gauge-track`, telemetry-panel.css
     * 153-166, 348): full width, 0.45rem (the coarse-pointer size; Android is always coarse), a
     * `--slate` floor with no edge and full rounding, and an INK fill that shifts to `--warning` at 75%
     * and `--danger` at 90%. Violet never fills a panel meter.
     */
    Panel,
}

/**
 * The one progressbar idiom (telemetry-readings.tsx:40-52 `UsageTrack`): a track plus a fill whose
 * tone shifts at 75 / 90 — the printed percentage always travels beside it. An absent reading
 * renders an empty track that announces nothing (never "0%"); a real one announces as a progress
 * bar named "<label> usage".
 *
 * Material: the track floor is `--line` with 6px corners (studio.css:850-851); the fill is `--violet`, `--amber` when high
 * (`:root .usage-track.is-high i`, globals.css:9140 beats the base `--warning`), `--danger` when
 * critical, with an `inset 0 1px 0 var(--lit-soft)` highlight. The fill's width/colour
 * transition (`var(--duration) var(--ease-out)`, globals.css 4490-4497) becomes a jump under
 * reduced motion.
 */
@Composable
fun UsageTrack(
    percent: Int?,
    label: String,
    modifier: Modifier = Modifier,
    placement: UsageTrackPlacement = UsageTrackPlacement.Statusline,
    /** tth-9dct: overrides the percent's own tone (the context meter warns against its auto-compact window). */
    toneOverride: UsageTone? = null,
    /** tth-9dct: a tick at this point (0-100) of the track, where the auto-compact window ends. */
    mark: Double? = null,
) {
    val t = LocalTetherTokens.current
    val reduced = LocalReducedMotion.current
    val tone = toneOverride ?: usageTone(percent)
    val panel = placement == UsageTrackPlacement.Panel
    val shape: Shape = if (panel) RoundedCornerShape(percent = 50) else RoundedCornerShape(6.dp)
    val floor = if (panel) t.slate else t.line
    val meter = placement == UsageTrackPlacement.Meter
    val border = if (meter) CssBorder(1.dp, t.lineStrong) else null
    val shadows = emptyList<CssShadow>()
    val duration = t.css.duration
    val easing = t.css.easeOut.toEasing()
    val width by animateFloatAsState(
        targetValue = (percent ?: 0) / 100f,
        animationSpec = if (reduced) snap() else tween(duration, easing = easing),
        label = "usage-track-width",
    )
    val fillColor by animateColorAsState(
        targetValue = if (panel) panelFillColor(t, tone) else fillColor(t, tone),
        animationSpec = if (reduced) snap() else tween(duration),
        label = "usage-track-tone",
    )
    // Not `size`: inside the mark's draw block that name must stay the DrawScope's size.
    val trackSize: Modifier = when (placement) {
        UsageTrackPlacement.Statusline -> Modifier.size(width = StatuslineTrackWidth, height = StatuslineTrackHeight)
        UsageTrackPlacement.Meter -> Modifier.fillMaxWidth().height(MeterTrackHeight)
        UsageTrackPlacement.Panel -> Modifier.fillMaxWidth().height(PanelTrackHeight)
    }
    Box(
        modifier
            .then(trackSize)
            .semantics {
                if (percent != null) {
                    contentDescription = tr("{label} usage", "label" to label)
                    progressBarRangeInfo = ProgressBarRangeInfo(percent.toFloat(), 0f..100f)
                }
            }
            // `.usage-track-mark`: 2dp of `--white` with a 1dp `--graphite` edge, over the fill; a point, not a level.
            .then(if (mark == null) Modifier else Modifier.drawWithContent {
                drawContent()
                val x = size.width * (mark / 100.0).toFloat()
                drawRect(t.graphite, topLeft = Offset(x - 2.dp.toPx(), -1.dp.toPx()), size = Size(4.dp.toPx(), size.height + 2.dp.toPx()))
                drawRect(t.white, topLeft = Offset(x - 1.dp.toPx(), 0f), size = Size(2.dp.toPx(), size.height))
            })
            .cssSurface(shape, floor, border, shadows),
    ) {
        if (width > 0f) {
            Box(
                Modifier
                    .padding(border?.width ?: 0.dp)
                    .fillMaxHeight()
                    .fillMaxWidth(width)
                    .cssSurface(shape, fillColor),
            )
        }
    }
}

private fun fillColor(t: TetherTokens, tone: UsageTone): Color = when (tone) {
    UsageTone.None -> t.violet
    UsageTone.High -> t.amber
    UsageTone.Critical -> t.danger
}

/** telemetry-panel.css 164-166: ink, then `--warning` / `--danger` (never violet). */
private fun panelFillColor(t: TetherTokens, tone: UsageTone): Color = when (tone) {
    UsageTone.None -> t.ink
    UsageTone.High -> t.warning
    UsageTone.Critical -> t.danger
}

/** `.inspector.ti .ti-gauge-track { height: 0.45rem }` (coarse pointer). */
val PanelTrackHeight: Dp = 7.2.dp

/** `.statusline .usage-track { width: 1.6rem }` and `:root .statusline .usage-track { height: 0.3rem }`. */
val StatuslineTrackWidth: Dp = 25.6.dp
val StatuslineTrackHeight: Dp = 4.8.dp

/** `:root .usage-track { height: 0.4rem }` (border-box). */
val MeterTrackHeight: Dp = 6.4.dp
