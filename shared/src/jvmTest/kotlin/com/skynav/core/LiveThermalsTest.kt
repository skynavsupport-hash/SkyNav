package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveThermalsTest {
    private fun fd(t: Long, alt: Double, thermalling: Boolean) = FlightData(
        timeMs = t, hasFix = true, lat = 18.75, lon = 73.54, altitude = alt, phase = FlightPhase.FLYING,
        thermal = ThermalState(circling = thermalling, thermalling = thermalling, coreEast = 100.0, coreNorth = 0.0))

    @Test fun reportsAfter45sOfLiftThenUpdatesAndOnExit() {
        val r = LiveThermals.Reporter()
        val out = ArrayList<LiveThermals.Report>()
        // 3 min climbing at 1.5 m/s
        for (s in 0..180) r.onFix(fd(s * 1000L, 1000.0 + 1.5 * s, true))?.let { out += it }
        r.onFix(fd(181_000, 1270.0, false))?.let { out += it }
        assertTrue(out.size >= 3)                       // at 45 s, then every 60 s, then on exit
        assertEquals(45_000L, out.first().endMs)
        val last = out.last()
        assertEquals(1.5, last.avg, 0.05)
        assertEquals(1000, last.bottom); assertEquals(1270, last.top)
        // core 100 m east of the glider
        assertEquals(73.54 + 100 / (111_195.0 * Math.cos(Math.toRadians(18.75))), last.lon, 1e-5)
        assertTrue(out.all { it.key == 0L })            // same thermal, same key
    }

    @Test fun weakOrShortCirclesAreNotReported() {
        val r = LiveThermals.Reporter()
        var any = false
        for (s in 0..30) if (r.onFix(fd(s * 1000L, 1000.0 + 2.0 * s, true)) != null) any = true
        if (r.onFix(fd(31_000, 1060.0, false)) != null) any = true
        for (s in 40..200) if (r.onFix(fd(s * 1000L, 1000.0 + 0.2 * (s - 40), true)) != null) any = true
        assertTrue(!any)
    }

    @Test fun leanIsUpwindBelowAndDownwindAbove() {
        // wind 15 km/h blowing towards the east (from the west)
        val w = Wind(east = 15 / 3.6, north = 0.0, quality = 3)
        // reported at 1400 m climbing 2 m/s; you at 1000 m: 200 s of climb → ~833 m upwind (west)
        val below = LiveThermals.lean(18.75, 73.54, 1400.0, 2.0, w, 1000.0)
        assertNotNull(below)
        assertEquals(-833.0, below!!.third, 5.0)
        assertTrue(below.second < 73.54)
        val above = LiveThermals.lean(18.75, 73.54, 1400.0, 2.0, w, 1600.0)!!
        assertTrue(above.second > 73.54)
        assertNull(LiveThermals.lean(18.75, 73.54, 1400.0, 2.0, Wind(1.0, 0.0, 3), 1000.0))   // light wind
        assertNull(LiveThermals.lean(18.75, 73.54, 1400.0, 2.0, null, 1000.0))
    }

    @Test fun coreFromTheTriggerWithTheWindThenAndNow() {
        // the same wind then and now: the same place as the simple lean
        val w = Wind(east = 15 / 3.6, north = 0.0, quality = 3)
        val dot = LiveThermals.Dot(18.75, 73.54, 2.0, 1400, 1600, 60, 1, windE = w.east, windN = 0.0)
        val p = LiveThermals.coreAt(dot, ground = 700.0, now = w, myAlt = 1000.0)!!
        val l = LiveThermals.lean(18.75, 73.54, 1400.0, 2.0, w, 1000.0)!!
        assertEquals(l.second, p.lon, 1e-6); assertEquals(833.0, p.shift, 5.0); assertEquals(270.0, p.bearing, 1.0); assertTrue(!p.turned)
        // reported in a west wind of 10 km/h (dot at 1200 m, ground 700 m, 2 m/s): the trigger is ~694 m west of the dot.
        // Now an east wind of 5 km/h and you at 1000 m: the core leans ~208 m further west of the trigger: ~900 m west.
        val d2 = LiveThermals.Dot(18.75, 73.54, 2.0, 1200, 1400, 600, 1, windE = 10 / 3.6, windN = 0.0)
        val q = LiveThermals.coreAt(d2, 700.0, Wind(east = -5 / 3.6, north = 0.0, quality = 3), 1000.0)!!
        assertEquals(903.0, q.shift, 5.0); assertEquals(270.0, q.bearing, 1.0); assertTrue(q.turned)
        // its trigger on the ground: ~694 m west of the dot (back down 500 m at 2 m/s in the 10 km/h west wind)
        val g = LiveThermals.trigger(d2, 700.0)!!
        assertEquals(18.75, g.first, 1e-6); assertEquals(-694.0, (g.second - 73.54) * 111_195.0 * Math.cos(Math.toRadians(18.75)), 5.0)
        assertNull(LiveThermals.trigger(d2.copy(windE = null), 700.0)); assertNull(LiveThermals.trigger(d2, null))
        // the simple lean got this one the wrong side (east), and only above 8 km/h of wind at all
        assertNull(LiveThermals.lean(18.75, 73.54, 1200.0, 2.0, Wind(-5 / 3.6, 0.0, 3), 1000.0))
        // no reporter's wind (older app) or no ground height yet: the simple lean
        val d3 = dot.copy(windE = null, windN = null)
        assertEquals(l.second, LiveThermals.coreAt(d3, 700.0, w, 1000.0)!!.lon, 1e-6)
        assertEquals(l.second, LiveThermals.coreAt(dot, null, w, 1000.0)!!.lon, 1e-6)
        // calm now, calm then: nothing to shift
        assertNull(LiveThermals.coreAt(dot.copy(windE = 0.0), 700.0, Wind(0.0, 0.0, 3), 1000.0))
    }

    @Test fun reportCarriesTheWindWhileClimbing() {
        val r = LiveThermals.Reporter(); var rep: LiveThermals.Report? = null
        for (i in 0..60) rep = r.onFix(fd(i * 1000L, 1000.0 + i * 2, true).copy(wind = Wind(2.0, -1.0, 3))) ?: rep
        assertNotNull(rep); assertEquals(2.0, rep!!.windE!!, 1e-9); assertEquals(-1.0, rep.windN!!, 1e-9)
    }

    @Test fun triggerHeightByHeightWithTheWindChangingWithHeight() {
        val toM = { lon: Double -> (lon - 73.54) * 111_195.0 * Math.cos(Math.toRadians(18.75)) }
        // climbed 1000–1400 m at 2 m/s in a west wind of 10 km/h; ground at 700 m
        val d = LiveThermals.Dot(18.75, 73.54, 2.0, 1200, 1400, 600, 1, windE = 10 / 3.6, windN = 0.0)
        // the same wind at every height: the same trigger as the simple way (~694 m west)
        val same = LiveThermals.triggerByHeight(d, 700.0, { Wind(10 / 3.6, 0.0, 3) })!!
        assertEquals(toM(LiveThermals.trigger(d, 700.0)!!.second), toM(same.second), 1.0)
        // the forecast has an east wind of 10 km/h below 1000 m: the low part of the column leaned west, so the
        // trigger is ~139 m EAST of the dot (up 300 m westwards in 150 s, then 200 m eastwards in 100 s), not 694 m west
        val shear = LiveThermals.triggerByHeight(d, 700.0, { h -> if (h < 1000) Wind(-10 / 3.6, 0.0, 3) else Wind(10 / 3.6, 0.0, 3) })!!
        assertEquals(139.0, toM(shear.second), 5.0)
        // forecast weaker than measured (5 km/h at the climb): below it, nudged towards the measured wind, more so close by
        val nudged = LiveThermals.triggerByHeight(d, 700.0, { Wind(5 / 3.6, 0.0, 3) })!!
        assertTrue(toM(nudged.second) > toM(same.second) && toM(nudged.second) < -400)
        // no forecast: the measured wind all the way (the simple trigger); nothing at all: null
        assertEquals(toM(same.second), toM(LiveThermals.triggerByHeight(d, 700.0, { null })!!.second), 1.0)
        assertNull(LiveThermals.triggerByHeight(d.copy(windE = null, windN = null), 700.0, { null }))
        assertNull(LiveThermals.triggerByHeight(d, null, { Wind(1.0, 0.0, 3) }))
    }

    @Test fun reportsTheCoreTheTurnThatClimbedBest() {
        // 120 s of climbing: 1 m/s while the core estimate is 100 m east, then 3 m/s from 60 s while it's 300 m east
        val r = LiveThermals.Reporter(); var rep: LiveThermals.Report? = null; var alt = 1000.0
        for (i in 0..120) {
            alt += if (i < 60) 1.0 else 3.0
            val d = fd(i * 1000L, alt, true).let { it.copy(thermal = it.thermal.copy(coreEast = if (i < 60) 100.0 else 300.0)) }
            rep = r.onFix(d) ?: rep
        }
        val east = (rep!!.lon - 73.54) * 111_195.0 * Math.cos(Math.toRadians(18.75))
        assertEquals(300.0, east, 15.0)                         // the strong part's centre, not the average (~200 m)
        assertTrue(rep.coreAlt!! > 1060 && rep.alt == rep.coreAlt)   // and its height, in the strong part
    }

    private fun turning(t: Long, alt: Double, trk: Double, circling: Boolean = true) = FlightData(
        timeMs = t, hasFix = true, lat = 18.75, lon = 73.54, altitude = alt, phase = FlightPhase.FLYING, groundSpeed = 9.0, track = trk,
        thermal = ThermalState(circling = circling, thermalling = circling, coreEast = 0.0, coreNorth = 0.0))

    @Test fun fiveTurnsAtOneMetreIsAThermal() {
        val r = LiveThermals.Reporter(); var last: LiveThermals.Report? = null
        // 25 s turns (14.4°/s), 150 s = 6 turns, 0.9 m/s: 135 m (under the 150 m gain)
        for (s in 0..150) r.onFix(turning(s * 1000L, 1000.0 + 0.9 * s, (s * 14.4) % 360))?.let { last = it }
        r.onFix(turning(151_000, 1136.0, 0.0, false))?.let { last = it }
        assertEquals('T', last!!.kind); assertTrue(last!!.turns!! >= 5.5)
    }

    @Test fun weakCirclingIsLiftAndBuildsToThermal() {
        val r = LiveThermals.Reporter(); val out = ArrayList<LiveThermals.Report>()
        // 0.4 m/s for 2 min (L), then 2 m/s for a minute: becomes T and stays T
        for (s in 0..120) r.onFix(turning(s * 1000L, 1000.0 + 0.4 * s, (s * 14.4) % 360))?.let { out += it }
        assertEquals('L', out.last().kind)
        for (s in 121..240) r.onFix(turning(s * 1000L, 1048.0 + 2.0 * (s - 120), (s * 14.4) % 360))?.let { out += it }
        assertEquals('T', out.last().kind)
        assertTrue(out.all { it.key == 0L })
    }

    @Test fun exploringBothWaysAtHalfAMetreIsLiftNotThermal() {
        assertEquals('L', LiveThermals.classify(0.6, 6.0, 0.7, 0.2, 100.0))     // turning both ways: searching
        assertEquals('T', LiveThermals.classify(0.65, 10.0, 0.8, 0.95, 300.0))   // weak but a thermal
        assertEquals('L', LiveThermals.classify(0.55, 10.0, 0.8, 0.95, 140.0))
        assertEquals('T', LiveThermals.classify(0.9, 6.0, 0.8, 0.9, 120.0))
        assertEquals('T', LiveThermals.classify(1.8, 3.2, 0.5, 0.4, 90.0))     // short but strong
        assertEquals(null, LiveThermals.classify(0.2, 8.0, 0.9, 1.0, 30.0))
    }

    @Test fun straightLineLiftBandHighUpButNotOnTheRidge() {
        fun straight(t: Long, alt: Double, agl: Double) = FlightData(timeMs = t, hasFix = true, lat = 18.75 + t / 1e9, lon = 73.54,
            altitude = alt, agl = agl, phase = FlightPhase.FLYING, groundSpeed = 10.0, track = 90.0, thermal = ThermalState())
        val r = LiveThermals.Reporter(); var got: LiveThermals.Report? = null
        for (s in 0..90) r.onFix(straight(s * 1000L, 1500.0 + 0.1 * s, 600.0))?.let { got = it }
        assertNotNull(got); assertEquals('L', got!!.kind); assertNull(got!!.turns)
        // the same along a ridge, 120 m above the slope: nothing
        val r2 = LiveThermals.Reporter(); var any = false
        for (s in 0..90) if (r2.onFix(straight(s * 1000L, 1000.0, 120.0)) != null) any = true
        assertTrue(!any)
        // gliding down normally at 600 m above ground: nothing
        val r3 = LiveThermals.Reporter(); any = false
        for (s in 0..90) if (r3.onFix(straight(s * 1000L, 1500.0 - 1.0 * s, 600.0)) != null) any = true
        assertTrue(!any)
    }
}
