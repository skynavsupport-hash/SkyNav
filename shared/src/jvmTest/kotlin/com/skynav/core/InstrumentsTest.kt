package com.skynav.core

import com.skynav.core.instruments.Inst
import com.skynav.core.instruments.Tone
import com.skynav.core.instruments.parsePages
import com.skynav.core.instruments.standardPages
import com.skynav.core.instruments.writePages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.skynav.core.instruments.Pages
import java.io.File

class InstrumentsTest {
    /** Saved layouts store instrument names: the shared list must be exactly the Android app's. */
    @Test fun sameInstrumentsAsAndroid() {
        val f = listOf("../app/src/main/java/com/skynav/ui/fly/InstrumentPages.kt", "app/src/main/java/com/skynav/ui/fly/InstrumentPages.kt")
            .map { File(it) }.firstOrNull { it.exists() } ?: return   // only where the Android sources are next to it
        val src = f.readText()
        val enumBody = src.substring(src.indexOf("enum class Inst("), src.indexOf("data class Shown"))
        val android = Regex("""^\s{4}([A-Z_]+)\(""", RegexOption.MULTILINE).findAll(enumBody).map { it.groupValues[1] }.toList()
        assertEquals(android, Inst.entries.map { it.name })
    }

    @Test fun everyInstrumentShowsSomething() {
        val d = FlightData(timeMs = 1_764_724_530_000L, hasFix = true, lat = 18.9, lon = 73.8, altitude = 1450.0, vario = 2.3, varioShown = 2.3,
            groundSpeed = 9.5, track = 270.0, glideRatio = 8.2, flightSeconds = 3725, agl = 120.0,
            wind = Wind(2.0, -3.0, 3, 1_764_724_500_000L, 1400.0), phase = FlightPhase.FLYING)
        for (i in Inst.entries) {
            val s = i.show(d, null, 330)
            assertTrue("${i.name} empty", s.value.isNotEmpty())
        }
        assertEquals("+2.3", Inst.VARIO.show(d).value); assertEquals(Tone.VARIO, Inst.VARIO.show(d).tone)
        assertEquals("1450", Inst.ALT.show(d).value)
        assertEquals(Tone.WARN, Inst.AGL.show(d).tone)                                   // under 150 m
        assertEquals("34", Inst.SPEED.show(d).value)                                     // 9.5 m/s → 34 km/h
        assertEquals("1:02", Inst.FLIGHT_TIME.show(d).value)                             // 1 h 2 min
        assertEquals("06:45", Inst.CLOCK.show(d, null, 330).value)                       // 01:15 UTC in India
    }

    @Test fun layoutsRoundTrip() {
        val p = standardPages()
        assertEquals(writePages(p), writePages(parsePages(writePages(p))))
        assertEquals(2, p.size)
        assertEquals(writePages(standardPages()), writePages(parsePages("old-format-without-positions")))
    }

    @Test fun sharedPagesComeBackTheSame() {
        val p = standardPages()
        val text = Pages.shareText(p, "landscape")
        assertEquals("landscape", Pages.shareShape(text))
        assertEquals(writePages(p), writePages(Pages.fromShare(text)!!))
        assertEquals(null, Pages.fromShare("hello"))
        // a newer app's instrument this one doesn't know is just left out
        val q = Pages.fromShare("SkyNav pages 1 portrait\nNOT_AN_INST@0,0,0.5,0.1,0;${Inst.entries.first().name}@0.5,0,0.5,0.1,0\n")!!
        assertEquals(1, q.single().size)
    }

    @Test fun duplicatedPageComesRightAfter() {
        val p = standardPages()
        val d = Pages.duplicated(p, 0)
        assertEquals(p.size + 1, d.size)
        assertEquals(writePages(listOf(p[0])), writePages(listOf(d[1])))
    }
}
