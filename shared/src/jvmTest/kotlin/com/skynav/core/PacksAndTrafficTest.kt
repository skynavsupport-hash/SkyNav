package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URL

class PacksAndTrafficTest {
    @Test fun packListAndAddressesAsAndroidReadsThem() {
        val idx = "https://skynav.co.in/gh/packs.json"
        val list = RegionPacks.parseIndex("""{"packs":[
            {"id":"sahyadri","name":"Sahyadri","bbox":[73.0,17.5,74.5,19.5],"built":"2026-11-20","group":"India",
             "map":{"file":"sahyadri.pmtiles?v=42","bytes":1000},"dem":{"file":"sahyadri-dem.pmtiles","bytes":500},
             "contours":{"file":"https://example.com/c.pmtiles","bytes":20}},
            {"id":"bir","name":"Bir","bbox":[76.5,31.9,76.9,32.2],"built":"2026-10-01","map":{"file":"/files/bir.pmtiles","bytes":10}}]}""", idx)
        assertEquals(2, list.size)
        val p = list[0]
        assertEquals(GeoBox(17.5, 73.0, 19.5, 74.5), p.box)
        // relative addresses resolve exactly as java.net.URL(base, file) does
        for (f in listOf("sahyadri.pmtiles?v=42", "sahyadri-dem.pmtiles", "/files/bir.pmtiles", "https://example.com/c.pmtiles", "sub/x.pmtiles"))
            assertEquals(URL(URL(idx), f).toString(), RegionPacks.resolve(idx, f))
        assertEquals(1520L, p.totalBytes)
        assertEquals("sahyadri.42.pmtiles", RegionPacks.fileNames(p).first)          // tag from ?v=
        assertEquals("bir.20261001.pmtiles", RegionPacks.fileNames(list[1]).first)  // else from the build date
        assertNull(RegionPacks.parseIndexOrNull("<html>404</html>", idx))
        // meta file round trip
        val meta = RegionPacks.metaJson(p, "sahyadri.42.pmtiles", "sahyadri-dem.42.pmtiles", null)
        val inst = RegionPacks.parseMeta(meta, "/packs") { it != "/packs/sahyadri-contours.pmtiles" }!!
        assertEquals("/packs/sahyadri.42.pmtiles", inst.mapPath); assertEquals("/packs/sahyadri-dem.42.pmtiles", inst.demPath)
        assertEquals("sahyadri", RegionPacks.packAt(listOf(inst), 18.7, 73.5)?.id)
        assertNull(RegionPacks.packAt(listOf(inst), 28.6, 77.2))
    }

    @Test fun terrainFromPackTilesAndCache() {
        val pm = javaClass.classLoader!!.getResource("test.pmtiles")!!.toURI().let { java.io.File(it).path }
        assertTrue(RegionPacks.isPmTiles(pm))
        assertFalse(RegionPacks.isPmTiles(javaClass.classLoader!!.getResource("panchgani_ozi.wpt")!!.toURI().let { java.io.File(it).path }))
        val c = TerrainCache()
        val asked = ArrayList<Triple<Int, Int, Int>>()
        c.onMissing = { z, x, y -> asked += Triple(z, x, y) }
        assertNull(c.at(18.9, 73.8)); assertNull(c.at(18.9001, 73.8001))
        assertEquals(1, asked.size)                                     // asked once per tile
        val (z, x, y) = asked[0]
        // a flat 1234 m tile, terrarium-encoded: 1234 + 32768 = 34002 = 132·256 + 210
        val rgba = ByteArray(256 * 256 * 4) { i -> when (i % 4) { 0 -> 132.toByte(); 1 -> 210.toByte(); 2 -> 0; else -> -1 } }
        c.put(z, x, y, TerrainCache.heightsFromRgba(rgba, 256, 256))
        assertEquals(1234.0, c.at(18.9, 73.8)!!, 1e-6)
    }

    @Test fun trafficWarningsAsAndroid() {
        val w = TrafficWatch()
        val s = TrafficWatch.Settings()
        val t0 = 1_764_724_530_000L
        val d = FlightData(timeMs = t0, hasFix = true, lat = 18.9, lon = 73.8, altitude = 1500.0, track = 0.0, groundSpeed = 10.0, phase = FlightPhase.FLYING)
        // an aircraft 600 m ahead, coming straight at us at the same height
        val plane = Traffic("x", "TEST", "C172", 'A', 18.9054, 73.8, 1500, 0.0, 150, 180, 0, currentTimeMillis())
        val r1 = w.check(listOf(plane), d, s, t0)
        assertNotNull(r1.conflict); assertEquals(2, r1.conflict!!.level)
        assertTrue(r1.alarm); assertTrue(r1.say!!.startsWith("Aircraft, 12 o'clock"))
        assertNotNull(r1.near)
        val r2 = w.check(listOf(plane), d, s, t0 + 1000)                // a second later: no new alarm, no repeat
        assertFalse(r2.alarm); assertNull(r2.say)
        assertTrue(w.check(listOf(plane), d, s, t0 + 4500).alarm)      // alarm again after 4 s
        val r4 = w.check(emptyList(), d, s, t0 + 6000)                  // gone
        assertEquals("Clear of traffic.", r4.say); assertNull(r4.conflict)
        assertNull(w.check(listOf(plane), d.copy(phase = FlightPhase.ON_GROUND), s, t0 + 7000).conflict)   // only while flying
    }
}
