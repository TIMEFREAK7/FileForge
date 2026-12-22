package io.github.timefreak7.fileforge.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/** Where the donut's ring sits and which segment a point is on. All lengths in pixels. */
class DonutRing(val cx: Float, val cy: Float, private val inner: Float, private val outer: Float, private val slots: Int) {
    /** The segment under ([x], [y]): 0 is centred at the top, then clockwise. Null in the hole or well outside. */
    fun slotAt(x: Float, y: Float): Int? {
        val r = hypot(x - cx, y - cy)
        if (r < inner * 0.7f || r > outer * 1.35f) return null
        val sweep = 360f / slots
        val angle = ((atan2(y - cy, x - cx) * 180 / PI + 90 + sweep / 2 + 360) % 360).toFloat()
        return (angle / sweep).toInt().coerceAtMost(slots - 1)
    }

    fun inHole(x: Float, y: Float) = hypot(x - cx, y - cy) <= inner

    companion object {
        /** Opens at ([x], [y]), nudged inward so the whole ring stays on screen and [bottom] clear of the lower edge. */
        fun openedAt(x: Float, y: Float, width: Float, height: Float, bottom: Float, inner: Float, outer: Float, slots: Int) = DonutRing(
            x.coerceAtMost(width - outer).coerceAtLeast(outer),
            y.coerceAtMost(height - outer - bottom).coerceAtLeast(outer),
            inner, outer, slots,
        )

        /**
         * Near an edge the ring is nudged, so a finger that has not moved is already on a segment. Segments
         * count only once the finger has moved [distance] from where it pressed.
         */
        fun hasMoved(pressX: Float, pressY: Float, x: Float, y: Float, distance: Float) = hypot(x - pressX, y - pressY) >= distance
    }
}
