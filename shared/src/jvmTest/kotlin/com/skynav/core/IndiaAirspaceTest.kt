package com.skynav.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** airspace/india.txt (converted from the eAIP by tools/eaip) reads with SkyNav's own OpenAir parser. */
class IndiaAirspaceTest {
    private fun file() = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "airspace/india.txt") }.firstOrNull { it.exists() }

    @Test fun parsesAndStaysInIndia() {
        val f = file() ?: return
        val text = f.readText()
        val list = OpenAir.parse(text)
        val written = Regex("(?m)^AC ").findAll(text).count()
        assertTrue(list.size == written, "parsed ${list.size} of $written")
        for (a in list) for ((lat, lon) in a.polygon) assertTrue(lat in 4.0..38.0 && lon in 66.0..99.0, "${a.name}: $lat $lon")
        // Pune: class D CTR up to FL80, and the IAF local flying area VAR 37 just east of Kamshet
        val pune = list.first { it.name == "Pune" }
        assertTrue(pune.cls == "D" && pune.ceiling.ref == AltRef.FL && pune.ceiling.value == 80.0)
        val var37 = list.first { it.name.startsWith("VAR37") }
        assertTrue(var37.cls == "R" && var37.floor.ref == AltRef.GND)
    }
}
