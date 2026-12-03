package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shared map GeoJSON must be byte-for-byte what the Android app drew before; the styles must be valid JSON. */
class MapOverlaysTest {
    private val task = Xctsk.parse("""{"taskType":"CLASSIC","version":1,"earthModel":"WGS84",
          "turnpoints":[
            {"type":"TAKEOFF","radius":400,"waypoint":{"name":"TO","lat":18.92,"lon":73.82,"altSmoothed":1200}},
            {"type":"SSS","radius":5000,"waypoint":{"name":"S","lat":18.92,"lon":73.82,"altSmoothed":1200}},
            {"radius":1000,"waypoint":{"name":"TP \"1\"","lat":19.1,"lon":73.9,"altSmoothed":900}},
            {"radius":2000,"waypoint":{"name":"TP2","lat":19.0,"lon":74.1,"altSmoothed":700}},
            {"type":"ESS","radius":1000,"waypoint":{"name":"G","lat":18.8,"lon":74.0,"altSmoothed":500}}],
          "sss":{"type":"RACE","direction":"EXIT","timeGates":["11:30:00Z"]},
          "goal":{"type":"LINE","deadline":"16:00:00Z"}}""")

    private val air = OpenAir.parse("""
        AC R
        AN DANGER ONE
        AL GND
        AH FL95
        DP 18:55:00 N 073:40:00 E
        DP 18:55:00 N 073:50:00 E
        DP 18:45:00 N 073:50:00 E
        AC CTR
        AN PUNE CTR
        AL GND
        AH 5000ft
        V X=18:35:00 N 073:55:00 E
        DC 10
    """.trimIndent())

    @Test fun sameGeoJsonAsAndroidHad() {
        val nav = TaskNavigator(task)
        val state = nav.onFix(Fix(1_764_724_530_000L, 18.95, 73.85, 1500.0, 1500.0, null, 9.0, 45.0, 5f), 1500.0)
        assertEquals(OrigNavLayers.cylindersJson(task, state), MapOverlays.cylindersJson(task, state))
        assertEquals(OrigNavLayers.cylindersJson(task, TaskState()), MapOverlays.cylindersJson(task, TaskState()))
        assertEquals(OrigNavLayers.routeJson(task), MapOverlays.routeJson(task))
        assertEquals(OrigNavLayers.routeJson(task, state.route), MapOverlays.routeJson(task, state.route))
        assertEquals(OrigNavLayers.nextLegJson(state, 18.95, 73.85), MapOverlays.nextLegJson(state, 18.95, 73.85))
        assertEquals(OrigNavLayers.startJson(task, true), MapOverlays.startJson(task, true))
        assertEquals(OrigNavLayers.startJson(task, false), MapOverlays.startJson(task, false))
        assertEquals(OrigNavLayers.airspaceJson(air, 18.9, 73.8), MapOverlays.airspaceJson(air, 18.9, 73.8))
        assertEquals(OrigNavLayers.homeJson(18.92, 73.82, 18.95, 73.85, true), MapOverlays.homeJson(18.92, 73.82, 18.95, 73.85, true))
        assertEquals(OrigNavLayers.gotoJson("Kam\"shet", 18.76, 73.47, 18.95, 73.85, true), MapOverlays.gotoJson("Kam\"shet", 18.76, 73.47, 18.95, 73.85, true))
        val wps = task.points.map { it.waypoint }
        assertEquals(OrigNavLayers.waypointsJson(wps, 18.95, 73.85), MapOverlays.waypointsJson(wps, 18.95, 73.85))
        val lat0 = 18.0; val lon0 = 73.8
        fun at(eKm: Double, nKm: Double) = (lat0 + nKm * 1000 / 111_195.0) to (lon0 + eKm * 1000 / (111_195.0 * Math.cos(Math.toRadians(lat0))))
        val b = at(10.0, 0.0); val p = at(5.0, 8.66)
        val fai = FaiAssistant.compute(lat0, lon0, b.first, b.second, p.first, p.second)
        assertEquals(OrigNavLayers.faiJson(fai), MapOverlays.faiJson(fai))
        for (id in listOf("a", "pilot-42", "ROH", "", "日本")) assertEquals(OrigNavLayers.buddyColor(id), MapOverlays.pilotColor(id))
    }

    @Test fun stylesAreValidJsonWithTheOverlays() {
        for (json in listOf(SkyNavMapStyle.build(null, 14), SkyNavMapStyle.build("KEY", 14),
                SkyNavMapStyle.darken(SkyNavMapStyle.build(null, 14)),
                SkyNavMapStyle.build(null, 12, "pmtiles://file:///a.pmtiles", "pmtiles://file:///d.pmtiles", "pmtiles://file:///c.pmtiles"),
                MapOverlays.rasterStyle("Topo", listOf("https://a.tile.opentopomap.org/{z}/{x}/{y}.png"), "© OpenTopoMap"))) {
            val merged = Json.parse(MapOverlays.withOverlays(json)).obj()
            val layers = merged["layers"].arr().map { it.obj()["id"].str() }
            assertTrue(layers.containsAll(listOf("track", "glider", "cyl-line", "air-fill", "wpt-label")))
            assertEquals(layers.size, layers.toSet().size)          // no duplicate ids
            val sources = merged["sources"].obj()
            for (l in merged["layers"].arr()) l.obj()["source"].str()?.let { assertTrue("source $it", it in sources) }
        }
        // the dark map really is dark
        assertTrue(SkyNavMapStyle.darken(SkyNavMapStyle.build(null, 14)).contains("\"background-color\": \"#141a20\""))
        // track and glider GeoJSON parse
        Json.parse(MapOverlays.trackJson(doubleArrayOf(18.9, 18.91, 18.92), doubleArrayOf(73.8, 73.81, 73.82), doubleArrayOf(0.0, 1.5, -2.0)))
        Json.parse(MapOverlays.gliderJson(18.9, 73.8, 245.0))
        Json.parse(MapOverlays.pilotsJson(listOf(MapOverlays.PilotDot("x", "ROH 1450 +1.2", 18.9, 73.8, 5))))
    }
}

class NavFilesTest {
    @Test fun badFilesGiveNullNotExceptions() {
        org.junit.Assert.assertNull(NavFiles.task("not json"))
        org.junit.Assert.assertNull(NavFiles.qrTask("XCTSK:{broken"))
        org.junit.Assert.assertNull(NavFiles.qrTask("hello"))
        org.junit.Assert.assertNull(NavFiles.airspace("nothing here"))
        org.junit.Assert.assertNotNull(NavFiles.waypoints("x.cup", "garbage"))   // no waypoints, but no crash
        val t = NavFiles.task("""{"taskType":"CLASSIC","version":1,"turnpoints":[{"type":"TAKEOFF","radius":400,"waypoint":{"name":"TO","lat":18.9,"lon":73.8}},{"radius":1000,"waypoint":{"name":"G","lat":19.0,"lon":73.9}}],"goal":{"type":"CYLINDER"}}""")
        org.junit.Assert.assertNotNull(t)
        val qr = NavFiles.taskQr(t!!)!!
        assertEquals(2, NavFiles.qrTask(qr)!!.points.size)                      // round trip through a QR code
        assertEquals("Takeoff", Waypoint.at("Takeoff", 1.0, 2.0, "").name)
    }
}

class TrafficMapTest {
    @Test fun sameThermalAndTrafficGeoJsonAsAndroidHad() {
        val th = listOf(LiveThermals.Dot(18.9, 73.8, 2.4, 1500, 2100, 300, 3, 1.0, -2.0, 'T'),
            LiveThermals.Dot(18.95, 73.85, 0.8, 1200, 1500, 5000, 1, null, null, 'L'))
        assertEquals(OrigNavLayers.liveThermalsJson(th), MapOverlays.liveThermalsJson(th))
        assertEquals(OrigNavLayers.liveThermalsJson(th, listOf(18.91 to 73.81, null)), MapOverlays.liveThermalsJson(th, listOf(18.91 to 73.81, null)))
        val now = 1_764_724_530_000L
        val tr = listOf(Traffic("a1", "VT-ABC", "A320", 'A', 18.92, 73.82, 1800, -4.0, 250, 90, 12, now),
            Traffic("h2", "", "EC35", 'H', 18.88, 73.79, 1300, null, null, 180, 40, now))
        assertEquals(OrigNavLayers.trafficJson(tr, 18.9, 73.8, 1500.0), MapOverlays.trafficJson(tr, 18.9, 73.8, 1500.0))
        val c = TrafficAlert.conflict(listOf(Traffic("x", "TEST", "C172", 'A', 18.905, 73.8, 1500, 0.0, 150, 180, 0, currentTimeMillis())),
            18.9, 73.8, 1500.0, 0.0, 10.0, 0.0)
        assertEquals(OrigNavLayers.conflictJson(c, 18.9, 73.8, 18.905, 73.8), MapOverlays.conflictJson(c, 18.9, 73.8, 18.905, 73.8))
        assertEquals(OrigNavLayers.conflictJson(null, 18.9, 73.8, 0.0, 0.0), MapOverlays.conflictJson(null, 18.9, 73.8, 0.0, 0.0))
        org.junit.Assert.assertNotNull(c)
    }
}
