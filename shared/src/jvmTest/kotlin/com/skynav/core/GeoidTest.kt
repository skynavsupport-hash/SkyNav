package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Test

class GeoidTest {
    @Test fun knownGeoidHeights() {
        assertEquals(17.2, Geoid.n(0.0, 0.0), 2.0)          // EGM96 at 0°, 0°
        assertEquals(-71.7, Geoid.n(18.75, 73.54), 3.0)    // Kamshet
        assertEquals(886.0, Geoid.msl(816.0, 18.748, 73.544), 3.0)
    }
}
