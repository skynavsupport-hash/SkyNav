package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class FlightOrDriveTest {
    private val k = 111_195.0

    /** A 10-minute drive at 30 km/h on flat ground, terrain known: undone after 3 minutes. */
    @Test fun drivingIsNotAFlight() {
        val d = FlightDetector()
        var phases = mutableListOf<FlightPhase>()
        for (i in 0 until 600) {
            val f = Fix(i * 1000L, 18.70 + i * 8.3 / k, 73.40, 560.0, null, null, 8.3, 0.0, 5f)
            d.onFix(f, 0.0, 560.0 + (i % 7), false, agl = 3.0 + (i % 5))?.let { phases += it }
        }
        // one false start, undone after 3 minutes, then no more "flights" for the rest of the drive
        assertEquals(listOf(FlightPhase.FLYING, FlightPhase.ON_GROUND), phases)
        assertNull(d.takeoffTimeMs)
        // parked 2 minutes at launch, then a real takeoff works again
        for (i in 600 until 730) d.onFix(Fix(i * 1000L, 18.75, 73.40, 900.0, null, null, 0.2, 0.0, 5f), 0.0, 900.0, false, agl = 2.0)
        var up: FlightPhase? = null
        for (i in 730 until 800) d.onFix(Fix(i * 1000L, 18.75 + (i - 730) * 9.0 / k, 73.40, 900.0, null, null, 9.0, 0.0, 5f), -1.0, 900.0, false, agl = (i - 730) * 1.0)?.let { up = it }
        assertEquals(FlightPhase.FLYING, up)
    }

    /** A flight off a hill: AGL grows past 25 m within a minute, stays a flight. */
    @Test fun leavingTheHillIsAFlight() {
        val d = FlightDetector()
        var phases = mutableListOf<FlightPhase>()
        for (i in 0 until 400) {
            val f = Fix(i * 1000L, 18.70 + i * 9.0 / k, 73.40, 900.0, null, null, 9.0, 0.0, 5f)
            d.onFix(f, -1.0, 900.0 - i, false, agl = (i * 1.5).coerceAtMost(300.0))?.let { phases += it }
        }
        assertEquals(listOf(FlightPhase.FLYING), phases)
    }

    /** Top-to-bottom flight off a low training hill: never 25 m above the ground, but glides down. */
    @Test fun topToBottomOffALowHillIsAFlight() {
        val d = FlightDetector()
        var phases = mutableListOf<FlightPhase>()
        for (i in 0 until 100) {                       // 90 s glide at 9 m/s, 1.1 m/s sink: 1 in 8
            val f = Fix(i * 1000L, 18.70 + i * 9.0 / k, 73.40, 640.0, null, null, 9.0, 0.0, 5f)
            d.onFix(f, -1.1, 640.0 - 1.1 * i, false, agl = (i * 0.2).coerceAtMost(15.0))?.let { phases += it }
        }
        for (i in 100 until 160)                       // landed, standing
            d.onFix(Fix(i * 1000L, 18.70 + 100 * 9.0 / k, 73.40, 530.0, null, null, 0.2, 0.0, 5f), 0.0, 530.0, false, agl = 0.0)?.let { phases += it }
        assertEquals(listOf(FlightPhase.FLYING, FlightPhase.LANDED), phases)
    }

    /** Driving down a hill road (8 % grade): still not a flight. */
    @Test fun drivingDownhillIsNotAFlight() {
        val d = FlightDetector()
        var phases = mutableListOf<FlightPhase>()
        for (i in 0 until 240) {
            val f = Fix(i * 1000L, 18.70 + i * 8.3 / k, 73.40, 900.0, null, null, 8.3, 0.0, 5f)
            d.onFix(f, -0.66, 900.0 - 0.66 * i, false, agl = 2.0)?.let { phases += it }
        }
        assertEquals(listOf(FlightPhase.FLYING, FlightPhase.ON_GROUND), phases)
    }

    /** No terrain heights: the old behaviour (no AGL check). */
    @Test fun withoutTerrainNothingChanges() {
        val d = FlightDetector()
        var phases = mutableListOf<FlightPhase>()
        for (i in 0 until 400) {
            val f = Fix(i * 1000L, 18.70 + i * 8.3 / k, 73.40, 560.0, null, null, 8.3, 0.0, 5f)
            d.onFix(f, 0.0, 560.0, false, agl = null)?.let { phases += it }
        }
        assertEquals(listOf(FlightPhase.FLYING), phases)
    }

    private fun circle(ta: ThermalAssistant, t0: Int, seconds: Int, secPerTurn: Double, glitchEvery: Int = 0): ThermalState {
        var st = ThermalState()
        for (j in 0 until seconds) {
            val i = t0 + j
            val a = Math.toRadians(j * 360.0 / secPerTurn)
            val r = 9.0 * secPerTurn / (2 * Math.PI)
            val lat = 46.0 + r * cos(a) / k
            val lon = 8.0 + r * sin(a) / (k * cos(Math.toRadians(46.0)))
            var track = (j * 360.0 / secPerTurn + 90) % 360
            var acc = 5f
            if (glitchEvery > 0 && j % glitchEvery == 0) { track = (track + 150) % 360; acc = 40f }
            st = ta.onFix(Fix(i * 1000L, lat, lon, 1000.0, null, null, 9.0, track, acc), 1.0, 1000.0 + i * 0.5, null)
        }
        return st
    }

    /** [steps] seconds of turning at 18°/s, climbing [vario] (turned = (steps - 1) × 18°). */
    private fun spin(steps: Int, vario: Double): ThermalState {
        val ta = ThermalAssistant(); var st = ThermalState()
        for (j in 0 until steps) {
            val a = Math.toRadians(j * 18.0); val r = 9.0 * 20.0 / (2 * Math.PI)
            st = ta.onFix(Fix(j * 1000L, 46.0 + r * cos(a) / k, 8.0 + r * sin(a) / (k * cos(Math.toRadians(46.0))), 1000.0,
                null, null, 9.0, (j * 18.0 + 90) % 360, 5f), vario, 1000.0 + j * vario, null)
        }
        return st
    }

    /** In weak lift thermal mode starts after three quarters of a turn (270°), not before. */
    @Test fun startsAfter270Degrees() {
        assertFalse(spin(14, 0.5).circling)   // 234°
        assertTrue(spin(17, 0.5).circling)    // 288°
    }

    /** In strong lift half a turn is enough: 198° climbing 1.5 m/s starts it, the same turn at 0.5 m/s doesn't. */
    @Test fun strongLiftStartsAfter180Degrees() {
        assertTrue(spin(12, 1.5).circling)
        assertFalse(spin(12, 0.5).circling)
        assertFalse(spin(9, 1.5).circling)    // 144°: not yet half a turn
    }

    /** Slow, wide circles (45 s a turn) with GPS glitches keep thermal mode the whole climb. */
    @Test fun slowCirclesStayInThermalMode() {
        val ta = ThermalAssistant()
        circle(ta, 0, 30, 20.0)                        // a normal first turn starts it
        var off = 0
        for (k in 0 until 8) {
            val st = circle(ta, 30 + k * 45, 45, 45.0, glitchEvery = 13)
            if (!st.circling) off++
        }
        assertEquals(0, off)
    }

    /** Flying straight out of the thermal ends thermal mode within ~15 s. */
    @Test fun straightFlightEndsThermalMode() {
        val ta = ThermalAssistant()
        assertTrue(circle(ta, 0, 60, 22.0).circling)
        var endedAfter = -1
        for (j in 0 until 40) {
            val st = ta.onFix(Fix((60 + j) * 1000L, 46.0 + j * 9.0 / k, 8.0, 1000.0, null, null, 9.0, 0.0, 5f), -1.0, 1000.0, null)
            if (!st.circling) { endedAfter = j; break }
        }
        assertTrue("ended after $endedAfter s", endedAfter in 10..20)
        assertFalse(ta.onFix(Fix(101_000L, 46.0 + 41 * 9.0 / k, 8.0, 1000.0, null, null, 9.0, 0.0, 5f), -1.0, 1000.0, null).circling)
    }
}

/** Real recordings from 22 Nov 2026 (Kamshet): drives and a walk that were saved as flights, and the real flight that day. */
class RecordedNotFlightsTest {
    private fun replay(name: String, groundBias: Double?): Pair<FlightDetector, List<FlightPhase>> {
        val lines = javaClass.getResourceAsStream("/igc/$name")!!.bufferedReader().readLines().filter { it.startsWith("B") }
        val d = FlightDetector(); val ch = ArrayList<FlightPhase>()
        var pt: Long? = null; var plat = 0.0; var plon = 0.0
        val launch = lines.first().substring(30, 35).toDouble() + 70
        for (l in lines) {
            val t = (l.substring(1, 3).toInt() * 3600 + l.substring(3, 5).toInt() * 60 + l.substring(5, 7).toInt()) * 1000L
            val lat = l.substring(7, 9).toInt() + l.substring(9, 14).toInt() / 60000.0
            val lon = l.substring(15, 18).toInt() + l.substring(18, 23).toInt() / 60000.0
            val alt = l.substring(30, 35).toDouble() + 70
            val spd = pt?.let { Geo.distance(plat, plon, lat, lon) / ((t - it).coerceAtLeast(1) / 1000.0) } ?: 0.0
            pt = t; plat = lat; plon = lon
            // terrain model lower than the phone's GPS height by [groundBias] while on the ground
            val agl = groundBias?.let { if (launch < 700) it else null }
            d.onFix(Fix(t, lat, lon, alt, alt, null, spd, 0.0, 5f), 0.0, alt, false, agl)?.let { ch += it }
        }
        return d to ch
    }

    @Test fun driveSavedAsFlightIsUndone() {
        for (bias in listOf(30.0, 0.0, null)) {
            val (d, _) = replay("drive-2026-11-22.igc", bias)
            assertEquals(FlightPhase.ON_GROUND, d.phase)
        }
    }
    @Test fun shortCarParkTripIsUndoneOnLanding() {
        for (bias in listOf(30.0, null)) {
            val (d, ch) = replay("carpark-2026-11-22.igc", bias)
            assertEquals(FlightPhase.ON_GROUND, d.phase); assertTrue(FlightPhase.LANDED !in ch)
        }
    }
    @Test fun walkStoppedEarlyIsUnconfirmed() {
        val (d, _) = replay("walk-2026-11-22.igc", 30.0)
        assertTrue(d.phase == FlightPhase.ON_GROUND || d.unconfirmed())
    }
    @Test fun realFlightIsKept() {
        val (d, ch) = replay("flight-2026-11-22.igc", null)
        assertEquals(listOf(FlightPhase.FLYING, FlightPhase.LANDED), ch)
        assertTrue(!d.unconfirmed())
    }
}
