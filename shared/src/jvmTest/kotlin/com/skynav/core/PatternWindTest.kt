package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class PatternWindTest {
    /** Ground velocities flying [headings] at [air] m/s in a wind blowing towards (we, wn). */
    private fun legs(headings: List<Double>, air: Double, we: Double, wn: Double, perLeg: Int = 12) =
        headings.flatMap { h -> List(perLeg) { k -> val r = Math.toRadians(h + (k % 3 - 1) * 4.0)
            (air * sin(r) + we) to (air * cos(r) + wn) } }

    @Test fun landingPatternGivesTheWind() {
        // wind from the west at 3 m/s (blowing east); downwind, base, final, a turn in between: about 200° of directions
        val f = WindEstimator.patternFit(legs(listOf(90.0, 135.0, 180.0, 225.0, 270.0), 10.0, 3.0, 0.0))
        assertNotNull(f); f!!
        assertEquals(3.0, f.first, 0.3); assertEquals(0.0, f.second, 0.3)
    }

    @Test fun straightGlideGivesNothing() {
        assertNull(WindEstimator.patternFit(legs(listOf(90.0, 100.0, 110.0), 10.0, 3.0, 0.0)))
    }

    @Test fun lessThanHalfACircleGivesNothing() {
        assertNull(WindEstimator.patternFit(legs(listOf(0.0, 30.0, 60.0, 90.0), 10.0, 3.0, 0.0)))
    }

    @Test fun calmAir() {
        val f = WindEstimator.patternFit(legs(listOf(0.0, 60.0, 120.0, 180.0, 240.0), 10.0, 0.0, 0.0))!!
        assertEquals(0.0, hypot(f.first, f.second), 0.3)
    }
}
