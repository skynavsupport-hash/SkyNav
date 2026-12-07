package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AirSensorTest {
    @Test fun trendNeedsThirtySeconds() {
        assertNull(AirTrend.slopePerMinute((0..10).map { it * 2000L to 20.0 }))   // 20 s only
        val s = (0..30).map { it * 2000L to 20.0 + it * 2 * 0.5 / 60.0 }           // +0.5 °C/min for 60 s
        assertEquals(0.5, AirTrend.slopePerMinute(s)!!, 1e-6)
    }

    @Test fun cueLevels() {
        assertNull(AirTrend.cue(0.2, 0.3, null, null))
        assertEquals(1, AirTrend.cue(0.4, 0.3, null, null))
        assertEquals(1, AirTrend.cue(0.4, 0.3, 3.0, 2.5))
        assertEquals(2, AirTrend.cue(0.4, 0.3, 4.0, 2.5))
    }

    @Test fun varioWindUsedWhileFreshThenCirclingEstimate() {
        val fc = FlightComputer()
        val t0 = 1_700_000_000_000L
        fc.onExternalAir(ExternalReading(windMs = 5.0, windFromDeg = 270.0), t0)   // wind from the west, 18 km/h
        val w = fc.data.wind
        assertNotNull(w); w!!
        assertTrue(w.fromVario)
        assertEquals(5.0, w.speed, 1e-9)
        assertEquals(270.0, w.fromDeg, 1e-6)
        assertTrue(w.east > 4.99)   // air moves towards the east
        // a GPS fix 5 s later keeps the vario's wind; 20 s later it falls back (no circles flown: none)
        fc.onFix(Fix(t0 + 5000, 18.7, 73.5, 900.0, 830.0, null, 0.0, 0.0, 5f))
        assertTrue(fc.data.wind?.fromVario == true)
        fc.onFix(Fix(t0 + 20000, 18.7, 73.5, 900.0, 830.0, null, 0.0, 0.0, 5f))
        assertNull(fc.data.wind)
    }

    @Test fun takeoffCueOnTheGroundAndExpiry() {
        val fc = FlightComputer()
        val t0 = 1_700_000_000_000L
        for (i in 0..40) fc.onExternalAir(ExternalReading(tempC = 25.0 + i * 0.4 / 60.0 * 2), t0 + i * 2000L)  // +0.4 °C/min
        assertEquals(0.4, fc.data.tempTrend!!, 0.01)
        assertEquals(1, fc.data.thermalCue)
        fc.cueThreshold = 0.0
        fc.onExternalAir(ExternalReading(tempC = 25.6), t0 + 82_000)
        assertNull(fc.data.thermalCue)
        fc.expireAir(t0 + 100_000)
        assertNull(fc.data.airTemp)
    }

    @Test fun vectorVarioValuesAndGlideAverage() {
        val fc = FlightComputer(); fc.glideWindowSec = 10
        val t0 = 1_700_000_000_000L
        // glide 8, 10, 12 (×5 Hz for 2 s): averaged as height per metre → 1/((1/8+1/10+1/12)/3) ≈ 9.73, not 10
        var t = t0
        for (g in listOf(8.0, 10.0, 12.0)) repeat(10) { fc.onExternalAir(ExternalReading(vvGlide = g), t); t += 200 }
        assertEquals(9.73, fc.data.vvGlide!!, 0.01)
        // a near-zero reading (steep sink) doesn't blow the average up to infinity
        fc.onExternalAir(ExternalReading(vvGlide = 0.0), t); t += 200
        assertTrue(fc.data.vvGlide!! in 5.0..9.73)
        // climbing for the whole window: no glide ratio
        repeat(60) { fc.onExternalAir(ExternalReading(vvGlide = -5.0), t); t += 200 }
        assertNull(fc.data.vvGlide)
        // netto ~2 s average; IAS, heading, G as sent
        fc.onExternalAir(ExternalReading(nettoMs = 1.0), t); fc.onExternalAir(ExternalReading(nettoMs = 2.0), t + 200)
        assertEquals(1.5, fc.data.netto!!, 1e-9)
        fc.onExternalAir(ExternalReading(iasMs = 10.5, headingDeg = 275.0, gLoad = 1.8), t + 400)
        assertEquals(10.5, fc.data.ias!!, 1e-9); assertEquals(275.0, fc.data.vvHeading!!, 1e-9); assertEquals(1.8, fc.data.gLoad!!, 1e-9)
        assertTrue(ExternalReading(nettoMs = 0.1).isAir); assertTrue(!ExternalReading(batteryPercent = 80).isAir)
        // the vario goes silent: all cleared
        fc.expireAir(t + 400 + 16_000)
        assertNull(fc.data.netto); assertNull(fc.data.ias); assertNull(fc.data.vvGlide); assertNull(fc.data.vvHeading); assertNull(fc.data.gLoad)
    }

    @Test fun polarThroughItsThreePoints() {
        val p = Polar.CLASSES.getValue("B")
        assertEquals(1.06, p.sink(32 / 3.6), 1e-6); assertEquals(1.11, p.sink(36 / 3.6), 1e-6); assertEquals(1.90, p.sink(48 / 3.6), 1e-6)
        assertTrue(p.sink(42 / 3.6) in 1.2..1.7)
        // every class: sink rises steadily from trim to top speed, best sink below trim
        Polar.CLASSES.values.forEach { c -> assertTrue(c.sink(c.minSinkKmh / 3.6) < c.sink(c.trimKmh / 3.6)); var last = 0.0
            for (k in c.trimKmh.toInt()..c.fullKmh.toInt()) { val v = c.sink(k / 3.6); assertTrue(v >= last); last = v } }
        // 30° bank (n ≈ 1.155): sink × n^1.5 ≈ × 1.24
        val v = 36 / 3.6; val w = 9.81 * Math.tan(Math.toRadians(30.0)) / v
        assertEquals(1.11 * Math.pow(1 / Math.cos(Math.toRadians(30.0)), 1.5), p.sinkTurning(v, w), 1e-3)
        // own figures replace the class ones; nonsense ones are ignored
        val own = Polar.of("B", trimKmh = 40.0, trimSink = 1.2, fullKmh = 55.0, fullSink = 2.1)
        assertEquals(1.2, own.sink(40 / 3.6), 1e-6); assertEquals(2.1, own.sink(55 / 3.6), 1e-6)
        assertEquals(1.11, Polar.of("B", trimKmh = 5.0).sink(36 / 3.6), 1e-6)
        // every listed wing points at a class that exists, and no wing is listed twice
        assertTrue(Polar.WINGS.all { Polar.CLASSES.containsKey(it.second) && Polar.CLASS_NAMES.containsKey(it.second) })
        assertEquals(Polar.WINGS.size, Polar.WINGS.map { it.first }.toSet().size)
        // picker order: make A–Z, then class; same wings as the list
        assertEquals(Polar.WINGS.toSet(), Polar.WINGS_SORTED.toSet())
        assertEquals(listOf("BGD Adam 2", "BGD Magic 2"), Polar.WINGS_SORTED.filter { it.first.startsWith("BGD") }.take(2).map { it.first })
        assertEquals("Ozone Enzo 3", Polar.WINGS_SORTED.last { it.first.startsWith("Ozone") }.first)
        // one wing per entry; old combined names map to a listed wing
        assertTrue(Polar.WINGS.none { it.first.contains('/') })
        assertTrue(Polar.RENAMED.values.all { v -> Polar.WINGS.any { it.first == v } })
        // every class maps to an XContest category; combined list entries aren't sent as glider names
        assertEquals(listOf("A", "B", "B", "C", "C", "D", "Z"), Polar.CLASSES.keys.map { Polar.xcontestCategory(it) })
        assertEquals("", Polar.xcontestGlider("Niviuk Artik R / Artik R 2")); assertEquals("BGD Cure 2", Polar.xcontestGlider("BGD Cure 2"))
        // published speeds: used when the pilot set none, sinks keep the class glide; every one is a listed wing
        assertTrue(Polar.WING_SPEEDS.keys.all { k -> Polar.WINGS.any { it.first == k } })
        val cure = Polar.of("C2", wing = "BGD Cure 2"); val c2 = Polar.CLASSES.getValue("C2")
        assertEquals(39.0, cure.trimKmh, 1e-9); assertEquals(60.0, cure.fullKmh, 1e-9)
        assertEquals(c2.fullKmh / c2.fullSink, cure.fullKmh / cure.fullSink, 1e-6)
        assertEquals(45.0, Polar.of("C2", fullKmh = 45.0, wing = "BGD Cure 2").fullKmh, 1e-9)
        Polar.WING_SPEEDS.keys.forEach { k -> val c = Polar.of(Polar.WINGS.first { it.first == k }.second, wing = k); var last = 0.0
            for (s in c.trimKmh.toInt()..c.fullKmh.toInt()) { val v = c.sink(s / 3.6); assertTrue("$k at $s", v >= last); last = v } }
    }

    @Test fun nettoEstimateFollowsTheAirOnGlides() {
        // demo flight: airspeed 36 km/h, sink 1.1 straight / 1.3 circling, wind 3 m/s: true netto = vario + that sink
        val sim = ThermalSim(32.05, 76.71, 2400.0)
        val fc = FlightComputer(); fc.polar = Polar(32.0, 1.05, 36.0, 1.10, 47.0, 1.80)
        var t = 1_700_000_000_000L
        var s = sim.step(0.1)
        fc.onFix(Fix(t, s.lat, s.lon, s.altitude, s.altitude, null, s.groundSpeed, s.track, 4f)); fc.forceTakeoff(t)
        val truth = ArrayDeque<Double>(); val errs = ArrayList<Double>(); var shown = 0; var hErr = 0.0; var hN = 0
        repeat(12000) { i ->
            s = sim.step(0.1); t += 100
            fc.onPressure(1013.25 * Math.pow(1 - s.altitude / 44330.0, 5.255), t)
            truth.addLast(s.vario + if (s.circling) 1.3 else 1.1); while (truth.size > 50) truth.removeFirst()   // 5 s, as the estimate
            if (i % 10 == 9) {
                fc.onFix(Fix(t, s.lat, s.lon, s.altitude, s.altitude, null, s.groundSpeed, s.track, 4f))
                val e = fc.data.nettoEst
                if (e != null) { shown++; assertTrue(fc.data.airspeedEst!! in 7.0..13.0) }
                if (e != null && !s.circling && !fc.data.thermal.circling && i > 3000) errs += e - truth.average()
                // heading: direction of the air velocity = ground velocity − the sim's wind (2.8 E, 1.0 N)
                val h = fc.data.headingEst
                if (h != null && !s.circling && i > 3000) {
                    val r = Math.toRadians(s.track); val hTrue = (Math.toDegrees(kotlin.math.atan2(s.groundSpeed * kotlin.math.sin(r) - 2.8, s.groundSpeed * kotlin.math.cos(r) - 1.0)) + 360) % 360
                    var dh = h - hTrue; if (dh > 180) dh -= 360; if (dh < -180) dh += 360; hErr += kotlin.math.abs(dh); hN++
                }
            }
        }
        assertTrue("estimate shown: $shown s", shown > 300)
        assertTrue("glide samples ${errs.size}", errs.size > 200)
        val bias = errs.average(); val mae = errs.map { kotlin.math.abs(it) }.average()
        println("netto estimate on glides: bias %.2f m/s, mean error %.2f m/s over %d s".format(bias, mae, errs.size))
        assertTrue("bias $bias", kotlin.math.abs(bias) < 0.25)
        assertTrue("mean error $mae", mae < 0.4)
        println("heading estimate on glides: mean error %.1f° over %d s".format(hErr / hN, hN))
        assertTrue("heading error ${hErr / hN}", hN > 200 && hErr / hN < 8.0)
        assertNotNull(fc.data.windCircles)
    }
}
