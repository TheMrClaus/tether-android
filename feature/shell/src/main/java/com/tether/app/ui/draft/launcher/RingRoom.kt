package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import com.tether.app.ui.components.LocalKeyboardInset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/** The focus ring's reach: 2dp offset + 2dp stroke. */
internal val RING_ROOM = 4.dp

/** Test seam only: false turns [ringRoom] off so a negative control can show the clip it prevents (always true in the app). */
internal val LocalRingRoomOn = androidx.compose.runtime.compositionLocalOf { true }

/**
 * Keeps the focus ring whole when focus scrolls the node into view. A focused field or tile asks its scrolling
 * ancestor to reveal its own rectangle only, so it lands flush on the viewport's edge and the ring on that side
 * is cut. This answers that request with the whole node grown by the ring's reach. It must be the FIRST
 * modifier of the node so the focusable's request passes through it.
 *
 * The on-screen keyboard usually opens AFTER focus lands: it shrinks the options' viewport and nothing asks to reveal the
 * node again, so it stays under the prompt box. While the node (or anything inside it) holds focus, a change of the
 * keyboard's height therefore asks again, through the same responder.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.ringRoom(): Modifier {
    if (!LocalRingRoomOn.current) return this
    val density = LocalDensity.current
    val size = remember { arrayOf(IntSize.Zero) }
    val requester = remember { BringIntoViewRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    val keyboard = LocalKeyboardInset.current.current()
    LaunchedEffect(hasFocus, keyboard) {
        if (hasFocus) {
            // The keyboard's change is laid out by the next frame; ask once the viewport has its new height.
            androidx.compose.runtime.withFrameNanos { }
            requester.bringIntoView()
        }
    }
    val responder = remember(density) {
        object : BringIntoViewResponder {
            override fun calculateRectForParent(localRect: Rect): Rect {
                val ring = with(density) { RING_ROOM.toPx() }
                val whole = Rect(-ring, -ring, size[0].width + ring, size[0].height + ring)
                return Rect(
                    minOf(localRect.left, whole.left), minOf(localRect.top, whole.top),
                    maxOf(localRect.right, whole.right), maxOf(localRect.bottom, whole.bottom),
                )
            }

            // The scrolling ancestor does the scroll; this node only widens what it is asked to reveal.
            override suspend fun bringChildIntoView(localRect: () -> Rect?) = Unit
        }
    }
    return this
        .bringIntoViewResponder(responder)
        .onFocusChanged { hasFocus = it.hasFocus }
        .bringIntoViewRequester(requester)
        .onSizeChanged { size[0] = it }
}
