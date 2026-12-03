package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.StringWriter
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class CoreTest {

    @Test fun igcCoordinatesAndAltitudes() {
        assertEquals("4613612N", IgcWriter.lat(46.226867))
        assertEquals("01909400W", IgcWriter.lon(-19.156667))
        assertEquals("3200000S", IgcWriter.lat(-32.0))
        assertEquals("-0012", IgcWriter.alt5(-12.4))
        assertEquals("01234", IgcWriter.alt5(1234.4))
        // rounding at a minute boundary must carry into the degrees
        assertEquals("1100000N", IgcWriter.lat(10.9999999))
    }

    @Test fun igcFileHasHeaderAndBRecords() {
        val sw = StringWriter()
        val w = IgcWriter(sw, IgcHeader(pilot = "Test Pilot", gliderType = "Ozone Rush 6"))
        val t0 = 1_731_580_000_000L // 2024-11-14 10:26:40 UTC
        w.writeFix(Fix(t0, 18.5, 73.8, 1200.0, 1290.0, 1250.0, 8.0, 90.0, 5f))
        w.writeFix(Fix(t0 + 1000, 18.5001, 73.8001, 1201.0, 1291.0, 1251.0, 8.0, 90.0, 5f))
        val text = sw.toString()
        assertTrue(text.startsWith("AXSNSKYNAV\r\n"))
        assertTrue(text.contains("HFDTEDATE:141124,01\r\n"))
        assertTrue(text.contains("HFPLTPILOTINCHARGE:Test Pilot\r\n"))
        val b = text.lines().filter { it.startsWith("B") }
        assertEquals(2, b.size)
        assertEquals("B1026401830000N07348000EA0125001200", b[0].trim())
        assertEquals(35, b[0].trim().length)
    }

    @Test fun barometerRoundTrip() {
        assertEquals(0.0, Barometer.altitude(1013.25), 0.01)
        val alt = Barometer.altitude(900.0)
        assertTrue(alt in 980.0..1000.0)
        val qnh = Barometer.qnhFor(900.0, 1100.0)
        assertEquals(1100.0, Barometer.altitude(900.0, qnh), 0.5)
    }

    @Test fun kalmanTracksSteadyClimb() {
        val k = KalmanVario()
        val rnd = java.util.Random(1)
        var v = 0.0
        // 2.5 m/s climb, 40 Hz, noisy baro (±0.5 m)
        for (i in 0..2000) {
            val t = i * 25L
            val alt = 1000 + 2.5 * t / 1000.0 + rnd.nextGaussian() * 0.5
            v = k.update(alt, t)
        }
        assertEquals(2.5, v, 0.3)
    }

    @Test fun windFromCircling() {
        // Glider circles at 10 m/s airspeed, 20 s per turn, in a 4 m/s wind blowing FROM the west
        // (air moves towards east => east = +4).
        val est = WindEstimator()
        val windE = 4.0; val windN = 0.0
        var lat = 46.0; var lon = 8.0
        for (i in 0 until 60) {
            val heading = (i * 18.0) % 360
            val h = Math.toRadians(heading)
            val ve = 10 * sin(h) + windE
            val vn = 10 * cos(h) + windN
            val gs = kotlin.math.hypot(ve, vn)
            val track = (Math.toDegrees(kotlin.math.atan2(ve, vn)) + 360) % 360
            lat += vn / 111_000.0; lon += ve / (111_000.0 * cos(Math.toRadians(lat)))
            est.onFix(Fix(i * 1000L, lat, lon, 1000.0, null, null, gs, track, 5f), circling = true)
        }
        val w = est.wind
        assertNotNull(w)
        assertEquals(4.0, w!!.speed, 0.6)
        assertTrue("from west, got ${w.fromDeg}", abs(Geo.angleDiff(w.fromDeg, 270.0)) < 15)
    }

    @Test fun circlingInSinkIsNotAThermal() {
        fun run(vario: Double): ThermalState {
            val ta = ThermalAssistant(); var st = ThermalState()
            for (i in 0 until 40) {
                val a = Math.toRadians(i * 18.0)
                val lat = 46.0 + 30 * cos(a) / 111_195.0
                val lon = 8.0 + 30 * sin(a) / (111_195.0 * cos(Math.toRadians(46.0)))
                st = ta.onFix(Fix(i * 1000L, lat, lon, 1000.0, null, null, 9.0, (i * 18.0 + 90) % 360, 5f), vario, 1000.0 + vario * i, null)
            }
            return st
        }
        val sink = run(-1.2); assertTrue(sink.circling); assertFalse(sink.thermalling)
        val spiral = run(-6.0); assertFalse(spiral.thermalling)
        val lift = run(1.5); assertTrue(lift.circling); assertTrue(lift.thermalling)
    }

    @Test fun thermalAssistantFindsCore() {
        // Glider circles with radius ~30 m around (0,0); lift is strongest 40 m north of the
        // circle centre, so the estimated core should sit north of the circle centre.
        val ta = ThermalAssistant()
        val lat0 = 46.0; val lon0 = 8.0
        var state = ThermalState()
        for (i in 0 until 50) {
            val a = Math.toRadians(i * 18.0)
            val e = 30 * sin(a); val n = 30 * cos(a)
            val lat = lat0 + n / 111_195.0
            val lon = lon0 + e / (111_195.0 * cos(Math.toRadians(lat0)))
            val lift = 3.0 - kotlin.math.hypot(e, n - 40) / 25.0
            val track = (i * 18.0 + 90) % 360
            state = ta.onFix(Fix(i * 1000L, lat, lon, 1000.0, null, null, 9.0, track, 5f), lift, 1000.0 + i, null)
        }
        assertTrue(state.circling)
        assertNotNull(state.coreNorth)
        // Convert core (relative to glider) back to absolute north offset
        val gliderN = 30 * cos(Math.toRadians(49 * 18.0))
        val coreAbsN = gliderN + state.coreNorth!!
        assertTrue("core should be north of centre, got $coreAbsN", coreAbsN > 10)
    }

    @Test fun flightComputerEndToEnd() {
        val fc = FlightComputer()
        val phases = mutableListOf<FlightPhase>()
        fc.onPhaseChange = { p, _ -> phases += p }
        val launchMsl = 1300.0
        val qnh = Barometer.qnhFor(870.0, launchMsl)
        var t = 0L
        var alt = launchMsl
        var lat = 18.5
        // 60 s on launch, then 120 s gliding at 9 m/s ground speed, climbing 1.5 m/s
        for (s in 0 until 180) {
            val flying = s >= 60
            for (k in 0 until 25) { // 25 Hz baro
                val tt = t + k * 40L
                val a = alt + (if (flying) 1.5 * k * 0.04 else 0.0)
                val p = qnh * Math.pow(1 - a / 44330.0, 5.255)
                fc.onPressure(p, tt)
            }
            if (flying) { alt += 1.5; lat += 9.0 / 111_195.0 }
            t += 1000
            fc.onFix(Fix(t, lat, 73.8, alt - 90, alt, null, if (flying) 9.0 else 0.1, 0.0, 4f))
        }
        val d = fc.data
        assertEquals(listOf(FlightPhase.FLYING), phases)
        assertTrue(d.altitudeCalibrated)
        assertEquals(alt, d.altitude, 5.0)
        assertEquals(1.5, d.vario, 0.3)
        assertTrue(d.distanceFromTakeoff > 900)
    }

    @Test fun detectsTakeoffAndLanding() {
        val d = FlightDetector()
        var t = 0L
        repeat(5) { d.onFix(Fix(t, 0.0, 0.0, 0.0, null, null, 0.2, 0.0, 5f), 0.0); t += 1000 }
        assertEquals(FlightPhase.ON_GROUND, d.phase)
        var changed: FlightPhase? = null
        var lat = 0.0
        // a short hop off a hill: sinking 3 m/s (a real flight changes height; a level "flight" is a drive)
        var h = 600.0
        repeat(12) { lat += 9 / 111_000.0; h -= 3.0; d.onFix(Fix(t, lat, 0.0, h, null, null, 9.0, 0.0, 5f), -3.0, h)?.let { changed = it }; t += 1000 }
        assertEquals(FlightPhase.FLYING, changed)
        changed = null
        repeat(40) { d.onFix(Fix(t, lat, 0.0, h, null, null, 0.3, 0.0, 5f), 0.0, h)?.let { changed = it }; t += 1000 }
        assertEquals(FlightPhase.LANDED, changed)
    }
}
