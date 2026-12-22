package io.github.timefreak7.fileforge.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DonutRingTest {
    // A 1080 × 2400 screen at 420 dpi.
    private fun ring(x: Float, y: Float) = DonutRing.openedAt(x, y, 1080f, 2400f, 294f, 136f, 346f, 6)

    @Test fun stillFingerAtAnEdgePicksNothing() {
        for (x in listOf(50f, 1030f)) {
            val r = ring(x, 1200f)
            assertNotNull("the nudged ring puts a segment under the finger", r.slotAt(x, 1200f))
            assertFalse(DonutRing.hasMoved(x, 1200f, x, 1200f, 63f))
            assertFalse("a wobble is not a choice", DonutRing.hasMoved(x, 1200f, x + 20f, 1210f, 63f))
        }
    }

    @Test fun movedFingerPicks() = assertTrue(DonutRing.hasMoved(50f, 1200f, 150f, 1200f, 63f))

    @Test fun ringStaysOnScreen() {
        val r = ring(0f, 2390f)
        assertEquals(346f, r.cx, 0f)
        assertEquals(2400f - 346f - 294f, r.cy, 0f)
    }

    @Test fun segmentsRunClockwiseFromTheTop() {
        val r = ring(540f, 1200f)
        assertEquals(0, r.slotAt(540f, 960f))
        assertEquals(3, r.slotAt(540f, 1440f))
        assertNull(r.slotAt(540f, 1200f))
        assertNull(r.slotAt(540f, 700f))
    }
}
