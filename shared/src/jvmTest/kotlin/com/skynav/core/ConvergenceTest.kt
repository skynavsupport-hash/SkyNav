package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvergenceTest {
    private val lat = 18.75; private val lon = 73.50
    private val mLon = 111_195.0 * Math.cos(Math.toRadians(lat))
    private fun east(km: Double) = lon + km * 1000 / mLon

    @Test fun eastAndWestWindsMeetBetweenThePilots() {
        // A 10 km west of B. A has a west wind (blows east) 4 m/s, B an east wind (blows west) 1 m/s:
        // they meet 8 km east of A (nearer the weaker wind), the line runs north-south
        val a = Convergence.Obs(lat, lon, 1200.0, 4.0, 0.0, 60)
        val b = Convergence.Obs(lat, east(10.0), 1300.0, -1.0, 0.0, 60)
        val l = Convergence.fromWinds(listOf(a, b)).single()
        assertEquals(8.0, (l.lon - lon) * mLon / 1000, 0.05)
        assertEquals(lat, l.lat, 1e-6)
        assertEquals(l.aLon, l.bLon, 1e-6)                        // north-south
        assertEquals(5.0, l.closing, 1e-9); assertEquals(5.0 / 10_000, l.strength, 1e-9)
    }

    @Test fun noLineWhenTheWindsDontMeet() {
        val a = Convergence.Obs(lat, lon, 1200.0, 4.0, 0.0, 60)
        // same wind both sides; blowing apart; too far; too high apart; too old
        assertTrue(Convergence.fromWinds(listOf(a, Convergence.Obs(lat, east(10.0), 1200.0, 4.0, 0.0, 60))).isEmpty())
        assertTrue(Convergence.fromWinds(listOf(a.copy(east = -4.0), Convergence.Obs(lat, east(10.0), 1200.0, 4.0, 0.0, 60))).isEmpty())
        assertTrue(Convergence.fromWinds(listOf(a, Convergence.Obs(lat, east(20.0), 1200.0, -3.0, 0.0, 60))).isEmpty())
        assertTrue(Convergence.fromWinds(listOf(a, Convergence.Obs(lat, east(10.0), 2500.0, -3.0, 0.0, 60))).isEmpty())
        assertTrue(Convergence.fromWinds(listOf(a, Convergence.Obs(lat, east(10.0), 1200.0, -3.0, 0.0, 3600))).isEmpty())
        // a cross wind (south) on B doesn't count towards meeting
        assertTrue(Convergence.fromWinds(listOf(a, Convergence.Obs(lat, east(10.0), 1200.0, -0.3, -5.0, 60))).isEmpty())
    }

    @Test fun forecastGridFindsTheMeetingLine() {
        // 5 x 5 points 3 km apart; west of the middle column the wind blows east 3 m/s, east of it west 3 m/s
        val lats = DoubleArray(5) { lat + (it - 2) * 3000 / 111_195.0 }
        val lons = DoubleArray(5) { lon + (it - 2) * 3000 / mLon }
        val e = Array(5) { DoubleArray(5) { c -> if (c < 2) 3.0 else if (c > 2) -3.0 else 0.0 } }
        val n = Array(5) { DoubleArray(5) }
        val cells = Convergence.grid(lats, lons, e, n)
        // the middle column strongest (6 m/s closing over 6 km), the columns either side half that
        assertEquals(9, cells.size)
        cells.forEach { assertEquals(if (it.lon == lons[2]) -1e-3 else -5e-4, it.div, 1e-5) }
        // meeting lines: the winds cancel at the middle column, a north-south piece across each row
        val ls = Convergence.gridLines(lats, lons, e, n)
        assertEquals(5, ls.size)                                 // through the calm middle column, once per row
        ls.forEach { assertEquals(lons[2], it.lon, 1e-9) }
        val e2 = Array(5) { DoubleArray(5) { c -> if (c <= 2) 3.0 else -1.0 } }   // meet between columns 2 and 3
        val ls2 = Convergence.gridLines(lats, lons, e2, n)
        assertEquals(5, ls2.size)
        ls2.forEach { assertEquals(lons[2] + (lons[3] - lons[2]) * 0.75, it.lon, 1e-9); assertEquals(it.aLon, it.bLon, 1e-9) }
        // joined up: one chain of 4 pieces down the meeting line, no staircase
        val fr = Convergence.gridFronts(lats, lons, e2, n)
        assertEquals(4, fr.size)
        fr.forEach { assertEquals(it.aLon, it.bLon, 1e-9) }
        // wind that just dies out (easterly blowing into a calm area, nothing coming back): no meeting line
        val e4 = Array(5) { DoubleArray(5) { c -> if (c >= 3) -3.0 else 0.0 } }
        assertTrue(Convergence.gridLines(lats, lons, e4, n).isEmpty())
        // ... but with a westerly beyond the calm column, the line goes through the calm column
        val e5 = Array(5) { DoubleArray(5) { c -> if (c >= 3) -3.0 else if (c <= 1) 1.0 else 0.0 } }
        val ls5 = Convergence.gridLines(lats, lons, e5, n)
        assertEquals(5, ls5.size); ls5.forEach { assertEquals(lons[2], it.lon, 1e-9) }
        // a lone meeting point or two (a wiggle in an even wind): no line
        val e3 = Array(5) { r -> DoubleArray(5) { c -> if (r == 2 && c == 3) -1.5 else 1.0 } }
        assertTrue(Convergence.gridFronts(lats, lons, e3, n).isEmpty())
        // the calm wash: the calm strip between 3 m/s winds; none in an even light wind
        val wash = Convergence.calmWash(lats, lons, e, n)
        assertTrue(wash.isNotEmpty() && wash.all { kotlin.math.abs(it[1] - lons[2]) < (lons[3] - lons[2]) })
        assertTrue(Convergence.calmWash(lats, lons, Array(5) { DoubleArray(5) { 1.8 } }, n).isEmpty())
        // ... unless every light wind is shaded (as Windy)
        assertEquals(256, Convergence.calmWash(lats, lons, Array(5) { DoubleArray(5) { 1.8 } }, n, relative = false, feather = 0.0).size)
        // faded towards the grid's edge (no hard square): full in the middle, faint near the rim
        val soft = Convergence.calmWash(lats, lons, Array(5) { DoubleArray(5) { 1.8 } }, n, relative = false)
        val mid = soft.minByOrNull { kotlin.math.abs(it[0] - lats[2]) + kotlin.math.abs(it[1] - lons[2]) }!!
        val rim = soft.minByOrNull { it[0] + it[1] }!!
        assertEquals(1.0, mid[5], 1e-9); assertTrue(rim[5] < 0.5)
        // a calm evening (tiny differences): no shading
        val calm = Array(5) { r -> DoubleArray(5) { c -> 0.3 + 0.05 * ((r * 7 + c * 3) % 5) } }
        assertTrue(Convergence.grid(lats, lons, calm, Array(5) { r -> DoubleArray(5) { c -> -0.2 + 0.05 * ((r + c) % 3) } }).isEmpty())
        // all the same wind: nothing
        assertTrue(Convergence.grid(lats, lons, Array(5) { DoubleArray(5) { 3.0 } }, n).isEmpty())
    }

    @Test fun windSlowingDownwindMakesABand() {
        // A 10 km west of B, both west winds (blowing east): 5.5 m/s behind, 1.5 m/s ahead → a band, 4 m/s over 10 km
        val a = Convergence.Obs(lat, lon, 1200.0, 5.5, 0.0, 60, agl = 600.0)
        val b = Convergence.Obs(lat, east(10.0), 1300.0, 1.5, 0.0, 60, agl = 600.0)
        val band = Convergence.bandsFromWinds(listOf(a, b)).single()
        assertEquals(4.0, band.closing, 1e-9); assertEquals(4e-4, band.strength, 1e-9)
        assertEquals(4, band.corners.size)
        assertTrue(Convergence.fromWinds(listOf(a, b)).isEmpty())          // not a line: they don't meet head-on
        // speeding up downwind, a cross-wind gap, near the ground, or head-on: no band
        assertTrue(Convergence.bandsFromWinds(listOf(a.copy(east = 1.5), b.copy(east = 5.5))).isEmpty())
        assertTrue(Convergence.bandsFromWinds(listOf(a.copy(east = 0.0, north = 5.5), b.copy(east = 0.0, north = 1.5))).isEmpty())
        assertTrue(Convergence.bandsFromWinds(listOf(a, b.copy(agl = 150.0))).isEmpty())
        assertTrue(Convergence.bandsFromWinds(listOf(a, b.copy(east = -3.0))).isEmpty())
    }
}
