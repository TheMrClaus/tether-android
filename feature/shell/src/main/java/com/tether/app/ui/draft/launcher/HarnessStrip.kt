package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.i18n.trn
import com.tether.app.ui.components.CssBorder
import com.tether.app.ui.icons.ProviderBrand
import com.tether.app.ui.icons.ProviderTile
import com.tether.app.ui.theme.JetBrainsMono
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherDimens

/**
 * One tile of the launcher's harness strip (W10d-A spec §3). Plain UI parameters, no P1 type: the sheet maps
 * its joined catalog to these. [glyph] is the letter fallback for a harness with no verified logo (null: the
 * label's first letter); [accountCount] shows as " · N" only when it is above one.
 */
data class HarnessTileUi(
    val provider: String,
    val label: String,
    val glyph: String?,
    val available: Boolean,
    val accountCount: Int,
    /** What selection compares and reports; two tiles of one provider (ACP agents) differ here. Defaults to [provider]. */
    val id: String = provider,
)

/** Test seam only: a tile's interaction source by tile id, so a golden can drive the focus ring (empty in the app). */
internal val LocalHarnessTileSources = androidx.compose.runtime.compositionLocalOf<Map<String, MutableInteractionSource>> { emptyMap() }

/** The test tag of the strip, and of the tile with this id (the provider unless the tile sets one). */
const val HARNESS_STRIP_TAG = "launcher-harness-strip"
fun harnessTileTag(provider: String) = "launcher-harness-$provider"

fun harnessLogoTag(provider: String) = "launcher-harness-logo-$provider"

/** What the tile says to TalkBack: "Claude, 3 accounts" / "Gemini, unavailable" (spec §8). */
fun harnessTileDescription(tile: HarnessTileUi): String = when {
    !tile.available -> tr("{label}, unavailable", "label" to tile.label)
    tile.accountCount > 1 -> trn(tile.accountCount, "{label}, {n} account", "{label}, {n} accounts", "label" to tile.label)
    else -> tile.label
}

/**
 * `1 · Harness`: a sideways strip of one tile per harness (spec §3). Tap selects [HarnessTileUi.id];
 * an unavailable tile is disabled. Selected = `accentWash` fill + a 2dp `accent` edge (weight, not colour only).
 */
@Composable
fun HarnessStrip(
    tiles: List<HarnessTileUi>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** The sheet passes true: on first composition the selected tile is scrolled whole into view (12dp from the strip's edge). The strip alone keeps starting at tile one. */
    revealSelected: Boolean = false,
) {
    val state = rememberLazyListState()
    if (revealSelected) {
        val offset = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.roundToPx() }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            val index = tiles.indexOfFirst { it.id == selected }
            if (index > 0) state.scrollToItem(index, -offset)
        }
    }
    LazyRow(
        modifier = modifier.bleedHorizontally(4.dp).selectableGroup().semantics { contentDescription = tr("Harness") }.testTag(HARNESS_STRIP_TAG),
        state = state,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        // 4dp room on every side so the 2dp focus ring (2dp offset) is not clipped by the row; the row is
        // widened 4dp each way ([bleedHorizontally]) so the first tile still sits on the caller's edge.
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        // Spec §3: snaps to start (a fling never leaves a tile cut at the leading edge).
        flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(tiles, key = { it.id }) { tile ->
            HarnessTile(tile, selected = tile.id == selected, onClick = { onSelect(tile.id) })
        }
    }
}

/** Measures [by] wider on each side and places at -[by]: the content grows outward, the layout slot is unchanged. */
private fun Modifier.bleedHorizontally(by: Dp): Modifier = layout { measurable, c ->
    val px = by.roundToPx()
    val wide = c.copy(
        minWidth = if (c.hasBoundedWidth) c.minWidth + px * 2 else c.minWidth,
        maxWidth = if (c.hasBoundedWidth) c.maxWidth + px * 2 else c.maxWidth,
    )
    val p = measurable.measure(wide)
    val w = if (c.hasBoundedWidth) (p.width - px * 2).coerceAtLeast(0) else p.width
    layout(w, p.height) { p.place(-px, 0) }
}

@Composable
private fun HarnessTile(tile: HarnessTileUi, selected: Boolean, onClick: () -> Unit) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(t.css.rMd) // `.lnc-tile { border-radius: var(--r-md) }`
    val injected = LocalHarnessTileSources.current[tile.id]
    val source = remember(injected) { injected ?: MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val fill = when {
        selected -> t.accentWash
        else -> t.graphite
    }
    val edge = if (selected) CssBorder(2.dp, t.accent) else CssBorder(1.dp, t.line)
    val desc = harnessTileDescription(tile)
    val ringColor = t.accent
    Row(
        modifier = Modifier
            // First, so a focus-driven scroll reveals the tile with its ring (4dp each side), not flush on the strip's edge.
            .ringRoom()
            .heightIn(min = TetherDimens.touchTargetDp)
            .widthIn(min = TetherDimens.touchTargetDp)
            .testTag(harnessTileTag(tile.id))
            .drawBehind {
                if (focused) {
                    // 2dp `accent` outline, 2dp offset (spec §3).
                    val grow = 3.dp.toPx() // 2dp offset + half the 2dp stroke
                    drawRoundRect(
                        ringColor,
                        topLeft = Offset(-grow, -grow),
                        size = Size(size.width + grow * 2, size.height + grow * 2),
                        cornerRadius = CornerRadius(t.css.rMd.toPx() + grow),
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
            .background(fill, shape)
            // pressed: the translucent shade goes over the tile's own fill, never in place of it
            .then(if (pressed && !selected) Modifier.background(t.pressShade, shape) else Modifier)
            .border(edge.width, edge.color, shape)
            .selectable(
                selected = selected,
                enabled = tile.available,
                role = Role.RadioButton,
                interactionSource = source,
                indication = null,
                onClick = onClick,
            )
            .semantics { contentDescription = desc }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HarnessLogo(tile, selected)
        // The merged node speaks through its contentDescription (TalkBack prefers it over the visible texts).
        Text(
            tile.label,
            color = if (tile.available) t.white else t.faint,
            fontSize = 14.sp,
            fontWeight = FontWeight(650),
        )
        val count = when {
            !tile.available -> tr("Unavailable")
            tile.accountCount > 1 -> "· ${tile.accountCount}"
            else -> null
        }
        if (count != null) {
            Text(
                count,
                    color = if (tile.available) t.muted else t.faint,
                fontFamily = JetBrainsMono,
                fontSize = 11.sp,
            )
        }
    }
}

/** A verified brand mark gets the 1dp `lineStrong` ring; a letter fallback has none (web `.lnc-glyph:has(svg)`). */
internal fun harnessLogoHasRing(provider: String): Boolean =
    ProviderBrand.tile(provider, com.tether.app.ui.theme.tokensFor(com.tether.app.ui.theme.TetherSkin.Studio).css) != null

/**
 * The 24dp logo tile (radius 6). A verified mark takes its brand colours (skin-invariant) and gets a 1dp
 * `lineStrong` inner ring (web `.lnc-glyph:has(svg)`: the paper tile needs it on the white Light panel); a
 * letter fallback is a `slate` tile with a `white` mono 11sp letter, `accent` / `accentInk` when selected.
 */
@Composable
private fun HarnessLogo(tile: HarnessTileUi, selected: Boolean) {
    val t = LocalTetherTokens.current
    val shape = RoundedCornerShape(6.dp)
    val hasMark = harnessLogoHasRing(tile.provider)
    ProviderTile(
        provider = tile.provider,
        modifier = Modifier
            .size(24.dp)
            .testTag(harnessLogoTag(tile.provider))
            .then(if (hasMark) Modifier.border(1.dp, t.lineStrong, shape) else Modifier),
        fallback = tile.glyph ?: tile.label.take(1).uppercase(),
        shape = shape,
        background = if (selected) t.accent else t.slate,
        color = if (selected) t.accentInk else t.white,
        markSize = 14.dp,
        letterSize = 11.sp,
    )
}
