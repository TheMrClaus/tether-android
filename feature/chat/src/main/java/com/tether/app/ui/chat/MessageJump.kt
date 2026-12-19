package com.tether.app.ui.chat

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What a jump to one transcript row does: the timeline's (ConversationTimeline) and the context chip's / stub's (chat-view.tsx
 * :555-574 `jumpToMessage`): the row's top lands at [TimelineModel.JUMP_LINE] of the viewport, smooth for a short way and a snap
 * past two screens, a snap with reduced motion. [up] = the reader moves up through the list (leaves the bottom).
 */
internal class JumpPlan(val smooth: Boolean, val up: Boolean, val jumpLine: Float, val rowTop: Float?, val scrollOffset: Int)

internal fun planJump(listState: LazyListState, lazyIndex: Int, reducedMotion: Boolean): JumpPlan {
    val info = listState.layoutInfo
    val vh = info.viewportSize.height.toFloat()
    val jumpLine = vh * TimelineModel.JUMP_LINE
    val row = info.visibleItemsInfo.firstOrNull { it.index == lazyIndex }
    val rowTop = row?.let { (it.offset - info.viewportStartOffset).toFloat() }
    val distance = if (rowTop != null) {
        abs(rowTop - jumpLine)
    } else {
        val shown = info.visibleItemsInfo
        val average = if (shown.isEmpty()) vh else shown.sumOf { it.size }.toFloat() / shown.size
        abs(lazyIndex - listState.firstVisibleItemIndex) * average
    }
    val up = if (rowTop != null) rowTop < jumpLine else lazyIndex < listState.firstVisibleItemIndex
    // The row's top lands at 28% of the viewport (scrollOffset counts from past the top padding).
    val scrollOffset = -info.viewportStartOffset - jumpLine.roundToInt()
    return JumpPlan(TimelineModel.smoothJump(distance, vh, reducedMotion), up, jumpLine, rowTop, scrollOffset)
}

internal suspend fun runJump(listState: LazyListState, lazyIndex: Int, plan: JumpPlan) {
    if (!plan.smooth) {
        listState.scrollToItem(lazyIndex, plan.scrollOffset)
        return
    }
    // animateScrollToItem does not honour a negative offset exactly: glide to the row, then by what is left to the line.
    if (plan.rowTop == null) listState.animateScrollToItem(lazyIndex)
    val now = listState.layoutInfo.let { i -> i.visibleItemsInfo.firstOrNull { it.index == lazyIndex }?.let { (it.offset - i.viewportStartOffset).toFloat() } }
    if (now != null) listState.animateScrollBy(now - plan.jumpLine) else listState.scrollToItem(lazyIndex, plan.scrollOffset)
}

/** The jump to the agent message (turnId, blockId) in the transcript on screen; nothing when it is not loaded (the chip's and the stub's). */
internal val LocalMessageJump = staticCompositionLocalOf<((turnId: String, blockId: String) -> Unit)?> { null }
