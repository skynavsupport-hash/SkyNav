package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LandingReachTest {
    private val lat = 18.75; private val lon = 73.54
    private fun m(p: Pair<Double, Double>) = Math.hypot((p.first - lat) * 111_195.0, (p.second - lon) * 111_195.0 * Math.cos(Math.toRadians(lat)))

    @Test fun stillAirFlatGroundIsACircle() {
        // 200 m above flat ground, 10 m/s at 1.25 m/s sink = L/D 8: 1600 m every way
        val a = LandingReach.area(lat, lon, 900.0, 10.0, 1.25, null, { _, _ -> 700.0 }, 700.0)
        assertEquals(36, a.size)
        a.forEach { assertEquals(1600.0, m(it), 20.0) }
    }

    @Test fun windMakesItShortUpwindAndLongDownwind() {
        // wind from the north, 4 m/s (blows towards the south): north = 6 m/s over ground, south 14 m/s
        val a = LandingReach.area(lat, lon, 900.0, 10.0, 1.25, Wind(0.0, -4.0, 3), { _, _ -> 700.0 }, 700.0)
        assertEquals(200.0 / 1.25 * 6, m(a[0]), 25.0)      // north
        assertEquals(200.0 / 1.25 * 14, m(a[18]), 40.0)    // south
        // stronger than the wing: nothing upwind
        val b = LandingReach.area(lat, lon, 900.0, 10.0, 1.25, Wind(0.0, -11.0, 3), { _, _ -> 700.0 }, 700.0)
        assertEquals(0.0, m(b[0]), 1.0)
    }

    @Test fun risingGroundCutsItShort() {
        // ground rises eastwards 1 m every 10 m; the first 8 m count as flat: meet it where 200 - x/8 = x/10 - 8 → x ≈ 924 m
        val a = LandingReach.area(lat, lon, 900.0, 10.0, 1.25, null,
            { _, lo -> 700.0 + (lo - lon) * 111_195.0 * Math.cos(Math.toRadians(lat)) / 10 }, 700.0)
        assertEquals(924.0, m(a[9]), 20.0)
        assertTrue(m(a[27]) > 1600)   // and the ground falls away westwards: further that way
    }

    @Test fun upwindHalfIsIntoWind() {
        // wind from the west (blows east): west, north and south (across) are into wind, east is downwind
        val k = LandingReach.intoWind(36, Wind(4.0, 0.0, 3))
        assertTrue(k[27] && k[0] && k[18])                  // west, north, south
        assertTrue(!k[9] && !k[8] && !k[10])                 // east and around it
        assertEquals(19, k.count { it })                     // the half towards the wind, both 90° edges included
        // light wind: all of it
        assertTrue(LandingReach.intoWind(36, Wind(1.0, 0.0, 3)).all { it })
        assertTrue(LandingReach.intoWind(36, null).all { it })
    }

    @Test fun noisyFlatGroundStillGivesACircle() {
        // 13 m up over flat ground with ±6 m of noise in the data: still a circle (L/D 8: 104 m)
        val noisy = GroundElevation { la, lo -> 700.0 + 6 * Math.sin(la * 4.0e4) * Math.cos(lo * 3.0e4) }
        val a = LandingReach.area(lat, lon, 713.0, 10.0, 1.25, null, noisy, 700.0)
        a.forEach { assertEquals(104.0, m(it), 4.0) }
    }

    @Test fun spotWhereTheMeasuredGlideMeetsTheGround() {
        // 150 m up over flat ground, heading east at a measured glide of 6: 900 m east
        val p = LandingReach.spot(lat, lon, 850.0, 90.0, 6.0, { _, _ -> 700.0 }, 700.0)!!
        assertEquals(900.0, m(p), 12.0); assertEquals(lat, p.first, 1e-6)
        // towards ground rising 1 m every 10 m (first 8 m flat): 150 - x/6 = x/10 - 8 → x ≈ 592 m
        val q = LandingReach.spot(lat, lon, 850.0, 90.0, 6.0,
            { _, lo -> 700.0 + (lo - lon) * 111_195.0 * Math.cos(Math.toRadians(lat)) / 10 }, 700.0)!!
        assertEquals(592.0, m(q), 12.0)
        // no sensible glide, or already on the ground: none
        assertTrue(LandingReach.spot(lat, lon, 850.0, 90.0, 0.5, null, 700.0) == null)
        assertTrue(LandingReach.spot(lat, lon, 690.0, 90.0, 6.0, null, 700.0) == null)
    }

    @Test fun outerRingIncludesTheSpotWhenYouDoBetterThanTrim() {
        // wing: 10 m/s at 1.25 m/s sink (glide 8). Now: 12 m/s over the ground eastwards, west wind 2 m/s, glide 15
        val w = Wind(2.0, 0.0, 3)
        val now = LandingReach.nowGlide(12.0, 90.0, 15.0, w)!!
        assertEquals(10.0, now.first, 1e-9); assertEquals(0.8, now.second, 1e-9)
        val g = GroundElevation { _, _ -> 700.0 }
        val wing = LandingReach.area(lat, lon, 850.0, 10.0, 1.25, w, g, 700.0)
        val cur = LandingReach.area(lat, lon, 850.0, now.first, now.second, w, g, 700.0)
        val outer = LandingReach.farther(wing, cur, lat, lon)
        val spot = LandingReach.spot(lat, lon, 850.0, 90.0, 15.0, g, 700.0)!!
        assertEquals(m(spot), m(outer[9]), 25.0)                   // east: the ring reaches the spot (2250 m)
        outer.indices.forEach { assertTrue(m(outer[it]) >= m(wing[it]) - 1) }
        // in lift (glide 40) or hardly moving: no "now" glide
        assertTrue(LandingReach.nowGlide(12.0, 90.0, 40.0, w) == null && LandingReach.nowGlide(1.0, 90.0, 8.0, w) == null)
    }
}
