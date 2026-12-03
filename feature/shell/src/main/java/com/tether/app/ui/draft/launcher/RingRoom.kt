package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** The focus ring's reach: 2dp offset + 2dp stroke. */
internal val RING_ROOM = 4.dp

/** Test seam only: false turns [ringRoom] off so a negative control can show the clip it prevents (always true in the app). */
internal val LocalRingRoomOn = androidx.compose.runtime.compositionLocalOf { true }

/**
 * Keeps the focus ring whole when focus scrolls the node into view. A focused field or tile asks its scrolling
 * ancestor to reveal its own rectangle only, so it lands flush on the viewport's edge and the ring on that side
 * is cut. This answers that request with the whole node grown by the ring's reach (and [bottom] when the node
 * sits at the end of its scroll, where the body's bottom padding belongs in view too). It must be the FIRST
 * modifier of the node so the focusable's request passes through it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.ringRoom(bottom: Dp = RING_ROOM): Modifier {
    if (!LocalRingRoomOn.current) return this
    val density = LocalDensity.current
    val size = remember { arrayOf(IntSize.Zero) }
    val responder = remember(density, bottom) {
        object : BringIntoViewResponder {
            override fun calculateRectForParent(localRect: Rect): Rect {
                val ring = with(density) { RING_ROOM.toPx() }
                val below = with(density) { bottom.toPx() }
                val whole = Rect(-ring, -ring, size[0].width + ring, size[0].height + maxOf(ring, below))
                return Rect(
                    minOf(localRect.left, whole.left), minOf(localRect.top, whole.top),
                    maxOf(localRect.right, whole.right), maxOf(localRect.bottom, whole.bottom),
                )
            }

            // The scrolling ancestor does the scroll; this node only widens what it is asked to reveal.
            override suspend fun bringChildIntoView(localRect: () -> Rect?) = Unit
        }
    }
    return this.bringIntoViewResponder(responder).onSizeChanged { size[0] = it }
}
