package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficConflictTest {
    private val lat = 18.75; private val lon = 73.55
    private fun north(m: Double) = lat + m / 111_320.0
    private fun east(m: Double) = lon + m / (111_320.0 * Math.cos(Math.toRadians(lat)))
    private fun plane(n: Double, e: Double, alt: Int, trk: Int, kmh: Int, vr: Double = 0.0) =
        Traffic("x", "VTABC", "C172", 'A', north(n), east(e), alt, vr, kmh, trk, 0)

    @Test fun headOnSameHeightIsRed() {
        // 4 km north, flying south at 180 km/h, same height: straight through you
        val c = TrafficAlert.conflict(listOf(plane(4000.0, 0.0, 1500, 180, 180)), lat, lon, 1500.0, 0.0, 8.0, 0.0)
        assertNotNull(c); c!!
        assertEquals(2, c.level)
        assertEquals(TrafficAlert.Advice.RIGHT, c.advice)   // head-on: turn right
        assertTrue("enters the zone in about a minute: ${c.alert.inS}", c.alert.inS in 60..80)
        assertTrue(c.cross.isNotEmpty())
        assertNotNull(c.advice)
    }

    @Test fun passingWellAsideIsNothing() {
        // 4 km north, 3 km east, flying south: misses by 3 km
        assertNull(TrafficAlert.conflict(listOf(plane(4000.0, 3000.0, 1500, 180, 180)), lat, lon, 1500.0, 0.0, 8.0, 0.0))
    }

    @Test fun within1kmIsAmber() {
        val c = TrafficAlert.conflict(listOf(plane(4000.0, 800.0, 1500, 180, 180)), lat, lon, 1500.0, 0.0, 8.0, 0.0)
        assertEquals(1, c?.level)
    }

    @Test fun farAboveIsNothing() {
        assertNull(TrafficAlert.conflict(listOf(plane(4000.0, 0.0, 3000, 180, 180)), lat, lon, 1500.0, 0.0, 8.0, 0.0))
    }

    @Test fun descendingOntoYouCounts() {
        // 1500 m above, 6 km away, coming at you at 216 km/h and sinking 15 m/s: at your height as it reaches you
        val c = TrafficAlert.conflict(listOf(plane(6000.0, 0.0, 3000, 180, 216, -15.0)), lat, lon, 1500.0, 0.0, 0.0, 0.0)
        assertEquals(2, c?.level)
    }

    @Test fun beyond10kmIsNotChecked() {
        assertNull(TrafficAlert.conflict(listOf(plane(11_000.0, 0.0, 1500, 180, 400)), lat, lon, 1500.0, 0.0, 8.0, 0.0))
    }

    @Test fun adviceTurnsAwayFromItsPath() {
        // you fly east at 10 m/s; it comes from the north-east heading south-west, slightly to the north of you:
        // turning right (south) gets you out of its way
        val c = TrafficAlert.conflict(listOf(plane(2000.0, 2300.0, 1500, 225, 150)), lat, lon, 1500.0, 90.0, 10.0, 0.0)
        assertNotNull(c?.advice)
    }

    @Test fun simulatorTestCases() {
        // the simulator's ✈ test cases, you flying north at 10 m/s: 1 red, 2 amber, 3 red
        assertEquals(2, TrafficAlert.conflict(listOf(plane(4000.0, 0.0, 1500, 180, 180)), lat, lon, 1500.0, 0.0, 10.0, 0.0)?.level)
        assertEquals(1, TrafficAlert.conflict(listOf(plane(4000.0, 800.0, 1500, 180, 180)), lat, lon, 1500.0, 0.0, 10.0, 0.0)?.level)
        val c = TrafficAlert.conflict(listOf(plane(800.0, -5000.0, 2100, 90, 225, -7.5)), lat, lon, 1500.0, 0.0, 10.0, 0.0)
        assertEquals(2, c?.level)
        println("case 3: in ${c!!.alert.inS} s, advice ${c.advice}")
    }

    @Test fun goesWhenItTurnsAway() {
        val c = TrafficAlert.conflict(listOf(plane(4000.0, 0.0, 1500, 90, 180)), lat, lon, 1500.0, 0.0, 8.0, 0.0)
        assertNull(c)
    }

    // Settings → Air traffic → Pilot Red Zone / Pilot Amber Zone
    @Test fun smallerRedZone() {
        val p = listOf(plane(4000.0, 350.0, 1500, 180, 180))
        assertEquals(2, TrafficAlert.conflict(p, lat, lon, 1500.0, 0.0, 8.0, 0.0)?.level)                // 500 m: red
        val c = TrafficAlert.conflict(p, lat, lon, 1500.0, 0.0, 8.0, 0.0, redM = 200.0)
        assertEquals(1, c?.level)                                                                          // 200 m: amber
        assertEquals(200.0, TrafficAlert.conflict(listOf(plane(4000.0, 0.0, 1500, 180, 180)), lat, lon, 1500.0, 0.0, 8.0, 0.0, redM = 200.0)!!.zoneM, 0.1)
    }
    @Test fun smallerAmberZone() {
        val p = listOf(plane(4000.0, 800.0, 1500, 180, 180))
        assertEquals(1, TrafficAlert.conflict(p, lat, lon, 1500.0, 0.0, 8.0, 0.0)?.level)                // 1000 m: amber
        assertNull(TrafficAlert.conflict(p, lat, lon, 1500.0, 0.0, 8.0, 0.0, amberM0 = 500.0))            // 500 m: nothing
    }
}
