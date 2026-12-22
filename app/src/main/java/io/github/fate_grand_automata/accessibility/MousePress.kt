package io.github.fate_grand_automata.accessibility

import kotlin.math.hypot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal data class MousePoint(val x: Float, val y: Float)

/** A finger gesture that does what a mouse button did. One point is a tap or a hold, more are a drag. */
internal data class MouseGesture(val points: List<MousePoint>, val duration: Duration)

/**
 * Follows the mouse button from press to release. Nothing can be passed on before the release, because on
 * Android 14 and 15 every further mouse event would cut the gesture off.
 *
 * @param slop how far the mouse may slip during a click, in pixels
 */
internal class MousePress(private val start: MousePoint, private val slop: Float) {
    private val points = mutableListOf(start)

    fun moveTo(point: MousePoint) {
        val isDrag = points.size > 1 || hypot(point.x - start.x, point.y - start.y) > slop

        if (isDrag) {
            points += point
        }
    }

    fun release(heldFor: Duration) = MouseGesture(
        points = points.toList(),
        duration = when {
            points.size > 1 -> heldFor.coerceIn(shortestDrag, longest)
            heldFor < shortestHold -> tap
            else -> heldFor.coerceAtMost(longest)
        },
    )

    companion object {
        val tap = 50.milliseconds
        val shortestHold = 400.milliseconds
        val shortestDrag = 100.milliseconds
        val longest = 3.seconds
    }
}
