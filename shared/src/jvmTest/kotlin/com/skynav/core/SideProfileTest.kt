package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SideProfileTest {
    private val flat = GroundElevation { _, _ -> 600.0 }

    /** A ridge 3 km north of 18.7°N: 1100 m high, 400 m wide. */
    private val ridge = GroundElevation { lat, _ ->
        val north = (lat - 18.7) * 111_195.0
        if (north in 2800.0..3200.0) 1100.0 else 600.0
    }

    @Test fun flatGroundIsClearedWithTheRightMargin() {
        val r = SideProfile.compute(18.7, 73.4, 0.0, 4000.0, 1200.0, 8.0, flat, emptyList())
        assertNull(r.impactM)
        // 1200 − 4000/8 − 600 = 100 m left at the end of the line
        assertEquals(100.0, r.clearance!!, 1.0)
        assertEquals(4000.0, r.clearanceAtM!!, 1.0)
    }

    @Test fun ridgeAheadIsHitAndShortfallReported() {
        val r = SideProfile.compute(18.7, 73.4, 0.0, 6000.0, 1400.0, 7.0, ridge, emptyList(), samples = 121)
        assertNotNull(r.impactM)
        assertTrue(r.impactM!! in 2700.0..2900.0)
        // worst at the far edge (3.2 km): line at 1400 − 457 = 943 m, ridge 1100 m → 157 m short
        assertEquals(-157.0, r.clearance!!, 10.0)
    }

    @Test fun landingOnFlatGroundBehindTheHillIsNotShort() {
        // over the ridge with 43 m to spare (1600 − 3200/7 = 1143 m at its far edge), then down to the 600 m plain at ~7 km
        val r = SideProfile.compute(18.7, 73.4, 0.0, 10000.0, 1600.0, 7.0, ridge, emptyList(), samples = 201)
        assertEquals(7000.0, r.landsAtM!!, 100.0)
        assertEquals(43.0, r.clearance!!, 10.0)
    }

    @Test fun aHillFurtherOnDoesntMakeTheLandingShort() {
        // 650 m over the 600 m plain at L/D 5: down at ~250 m; the ridge at 2.8 km is far beyond that
        val r = SideProfile.compute(18.7, 73.4, 0.0, 4000.0, 650.0, 5.0, ridge, emptyList(), samples = 81)
        assertEquals(250.0, r.landsAtM!!, 60.0)
    }

    @Test fun onlyTheTerrainUpToTheTargetCounts() {
        // 1000 − 3000/8 = 625 m over the 600 m ground at the turnpoint; beyond it the line goes into the ground
        val r = SideProfile.compute(18.7, 73.4, 0.0, 8000.0, 1000.0, 8.0, flat, emptyList(), samples = 81, targetM = 3000.0, targetName = "TP1")
        assertEquals(25.0, r.clearance!!, 1.0)
        assertNull(r.landsAtM)
    }

    @Test fun windChangesTheGroundGlide() {
        val tail = Wind(east = 0.0, north = 3.0, quality = 3)   // blowing north, i.e. a tailwind flying north
        assertEquals(8.0 * 13.0 / 10.0, SideProfile.groundGlide(8.0, 0.0, tail), 0.01)
        assertEquals(8.0 * 7.0 / 10.0, SideProfile.groundGlide(8.0, 180.0, tail), 0.01)
        assertEquals(8.0, SideProfile.groundGlide(8.0, 90.0, tail), 0.01)
    }

    @Test fun airspaceAlongTheLineBecomesABand() {
        val box = Airspace("TMA", "C", AltLimit(1500.0, AltRef.MSL), AltLimit(3000.0, AltRef.MSL),
            listOf(18.72 to 73.3, 18.72 to 73.5, 18.75 to 73.5, 18.75 to 73.3))
        val r = SideProfile.compute(18.7, 73.4, 0.0, 8000.0, 1200.0, 8.0, flat, listOf(box), samples = 161)
        assertEquals(1, r.bands.size)
        val b = r.bands[0]
        assertEquals(2224.0, b.fromM, 60.0)
        assertEquals(1500.0, b.floor, 0.1)
    }

    @Test fun missingTerrainIsSkipped() {
        val r = SideProfile.compute(18.7, 73.4, 0.0, 4000.0, 1200.0, 8.0, { _, _ -> null }, emptyList())
        assertNull(r.impactM); assertNull(r.clearance)
    }

    @Test fun autoRangeGrowsWithHeight() {
        assertEquals(2000.0, SideProfile.autoRange(150.0, 7.0), 0.1)
        assertEquals(10000.0, SideProfile.autoRange(1000.0, 7.0), 0.1)
        assertEquals(20000.0, SideProfile.autoRange(3000.0, 9.0), 0.1)
    }
}
