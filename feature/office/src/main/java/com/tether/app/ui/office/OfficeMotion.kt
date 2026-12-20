package com.tether.app.ui.office

import androidx.compose.runtime.Composable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.composed
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import com.tether.app.protocol.office.pinchStep
import kotlin.math.hypot

/**
 * The pinch (office-view.tsx:700-712, pinchOf :87): two fingers, the distance against a base; past x1.25 is one step in, below x0.8 one step out, and the base
 * resets to the current distance after a step, on every finger down and on every finger up. It never consumes anything (one finger is the scroll's pan).
 */
internal class PinchTracker {
    private var base = 0.0

    private fun distanceOf(points: List<Offset>): Double? =
        if (points.size < 2) null else hypot((points[0].x - points[1].x).toDouble(), (points[0].y - points[1].y).toDouble())

    fun reset(points: List<Offset>) { base = distanceOf(points) ?: 0.0 }

    /** The step (+1 in, -1 out) and the fingers' midpoint, or null when the move is no step. */
    fun move(points: List<Offset>): Pair<Int, Offset>? {
        val d = distanceOf(points) ?: return null
        if (base == 0.0) return null
        val step = pinchStep(base, d)
        if (step == 0) return null
        base = d
        return step to Offset((points[0].x + points[1].x) / 2f, (points[0].y + points[1].y) / 2f)
    }
}

/** Observes every pointer event before the children, never consumes; [onStep] gets +1/-1 and the midpoint in this node's coordinates. */
internal fun Modifier.officePinch(onStep: (step: Int, mid: Offset) -> Unit): Modifier = composed {
    val latest = rememberUpdatedState(onStep)
    pointerInput(Unit) {
        val tracker = PinchTracker()
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val down = event.changes.filter { it.pressed }.map { it.position }
                if (event.changes.any { it.changedToDownIgnoreConsumed() || it.changedToUpIgnoreConsumed() }) tracker.reset(down)
                else tracker.move(down)?.let { (step, mid) -> latest.value(step, mid) }
            }
        }
    }
}

/**
 * The ONE animation loop of the office (office-view.tsx:516-578, M-5): server time advancing with the frame clock while the office is not still; null when still
 * (one frame per change, painted from the scene). A new scene rebases the loop on its own time. Driven by `withFrameNanos`, so a test clock drives it.
 */
@Composable
internal fun rememberOfficeFrameTime(scene: OfficeScene, still: Boolean): State<Double>? {
    if (still) return null
    val time = remember { mutableDoubleStateOf(scene.nowMs) }
    LaunchedEffect(scene.nowMs) {
        val base = scene.nowMs
        var start = -1L
        while (true) withFrameNanos { n ->
            if (start < 0) start = n
            time.doubleValue = base + (n - start) / 1_000_000.0
        }
    }
    return time
}
