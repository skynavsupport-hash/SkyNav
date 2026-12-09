package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos

class Phase2Test {

    // ---------- waypoints ----------

    @Test fun parsesCup() {
        val cup = """
            name,code,country,lat,lon,elev,style,rwdir,rwlen,freq,desc
            "Panchgani Launch","PG1",IN,1755.200N,07348.300E,1290.0m,1,,,,"West launch, table land"
            "Dhom LZ",L01,IN,1758.100N,07346.500E,2460ft,3,,,,
            -----Related Tasks-----
            "Task",...
        """.trimIndent()
        val w = WaypointParser.parse("site.cup", cup)
        assertEquals(2, w.size)
        assertEquals("Panchgani Launch", w[0].name)
        assertEquals(17 + 55.2 / 60, w[0].lat, 1e-6)
        assertEquals(73 + 48.3 / 60, w[0].lon, 1e-6)
        assertEquals(1290.0, w[0].elevation, 0.01)
        assertEquals("West launch, table land", w[0].description)
        assertEquals(2460 * 0.3048, w[1].elevation, 0.01)
        assertTrue(w[1].isLanding)
        // round trip
        val again = WaypointParser.parseCup(WaypointParser.toCup(w))
        assertEquals(w[0].lat, again[0].lat, 1e-5)
        assertEquals(w[1].lon, again[1].lon, 1e-5)
    }

    @Test fun parsesCompeGpsOziGeoGpx() {
        val compe = "G  WGS 84\nU  1\nW  A01 A 46.1234567ºN 6.7654321ºE 27-MAR-62 00:00:00 1234.000000 Launch west\n"
        val c = WaypointParser.parse("a.wpt", compe)
        assertEquals(1, c.size); assertEquals(46.1234567, c[0].lat, 1e-7); assertEquals(1234.0, c[0].elevation, 0.01)

        val ozi = "OziExplorer Waypoint File Version 1.1\nWGS 84\nReserved 2\nReserved 3\n" +
            "1,B02   ,  46.500000,   7.250000,36000.0,0, 1, 3, 0, 65535,Bridge, 0, 0, 0, 3281\n"
        val o = WaypointParser.parse("b.wpt", ozi)
        assertEquals(1, o.size); assertEquals(7.25, o[0].lon, 1e-9); assertEquals(1000.0, o[0].elevation, 0.5)

        val geo = "\$FormatGEO\nC03       N 46 30 00.00    E 007 15 00.00  1500  Church\n"
        val g = WaypointParser.parse("c.wpt", geo)
        assertEquals(46.5, g[0].lat, 1e-9); assertEquals("Church", g[0].description)

        val gpx = """<gpx><wpt lat="18.1" lon="73.9"><ele>800</ele><name>TP1</name></wpt></gpx>"""
        val x = WaypointParser.parse("d.gpx", gpx)
        assertEquals("TP1", x[0].name); assertEquals(800.0, x[0].elevation, 0.01)
    }

    // ---------- tasks ----------

    private fun wp(name: String, lat: Double, lon: Double, elev: Double = 0.0) = Waypoint(name, lat, lon, elev)

    /** Point [km] east/north of (46, 8). */
    private fun at(name: String, eKm: Double, nKm: Double, elev: Double = 0.0) =
        wp(name, 46 + nKm * 1000 / 111_195.0, 8 + eKm * 1000 / (111_195.0 * cos(Math.toRadians(46.0))), elev)

    @Test fun xctskRoundTrip() {
        val json = """{"taskType":"CLASSIC","version":1,"earthModel":"WGS84",
          "turnpoints":[
            {"type":"TAKEOFF","radius":400,"waypoint":{"name":"TO","lat":46.0,"lon":8.0,"altSmoothed":1500}},
            {"type":"SSS","radius":5000,"waypoint":{"name":"S","lat":46.0,"lon":8.0,"altSmoothed":1500}},
            {"radius":1000,"waypoint":{"name":"TP1","lat":46.2,"lon":8.1,"altSmoothed":900}},
            {"type":"ESS","radius":1000,"waypoint":{"name":"G","lat":46.1,"lon":8.3,"altSmoothed":500}}],
          "sss":{"type":"RACE","direction":"EXIT","timeGates":["11:30:00Z"]},
          "goal":{"type":"LINE","deadline":"16:00:00Z"}}"""
        val t = Xctsk.parse(json)
        assertEquals(4, t.points.size)
        assertEquals(TpType.SSS, t.points[1].type)
        assertEquals(5000.0, t.points[1].radius, 0.0)
        assertEquals(listOf(11 * 3600 + 1800), t.startGates)
        assertEquals(GoalType.LINE, t.goalType)
        val t2 = Xctsk.parse(Xctsk.write(t))
        assertEquals(t.points.map { it.waypoint.name }, t2.points.map { it.waypoint.name })
        assertEquals(t.startGates, t2.startGates)
        assertEquals(t.goalType, t2.goalType)
    }

    @Test fun goalLineWithEssAtGoalFacesTheLegBefore() {
        // A → B 20 km east, then ESS cylinder and goal line both at B: the line must be north–south
        // (at right angles to A→B).
        val task = Task(listOf(
            TaskPoint(at("A", 0.0, 0.0), TpType.TURNPOINT, 0.0),
            TaskPoint(at("B", 20.0, 0.0), TpType.ESS, 1000.0),
            TaskPoint(at("B", 20.0, 0.0), TpType.TURNPOINT, 200.0),
        ), goalType = GoalType.LINE)
        assertEquals("A", task.goalLineFrom().name)
        // ESS touched at 19 km, then on to the north–south line through B (an east–west line, as
        // before the fix, would have ended 200 m short)
        assertEquals(20_000.0, task.optimizedDistance(), 50.0)
    }

    @Test fun optimizedDistanceShortensByRadii() {
        // Straight line 0 → 20 km east → 40 km east, cylinders of 1 km on the middle and goal.
        val task = Task(listOf(
            TaskPoint(at("A", 0.0, 0.0), TpType.TURNPOINT, 0.0),
            TaskPoint(at("B", 20.0, 0.0), TpType.TURNPOINT, 1000.0),
            TaskPoint(at("C", 40.0, 0.0), TpType.TURNPOINT, 1000.0),
        ))
        // Middle cylinder is on the straight line (no saving); goal saves its radius.
        assertEquals(39_000.0, task.optimizedDistance(), 60.0)

        // Dog-leg: 10 km north, back down to 0 → cylinder of 2 km saves ~2×2 km
        val dog = Task(listOf(
            TaskPoint(at("A", 0.0, 0.0), radius = 0.0),
            TaskPoint(at("B", 0.0, 10.0), radius = 2000.0),
            TaskPoint(at("C", 0.0, 0.0), radius = 0.0),
        ))
        assertEquals(16_000.0, dog.optimizedDistance(), 60.0)
    }

    @Test fun navigatorStartsTagsAndReachesGoal() {
        val task = Task(
            points = listOf(
                TaskPoint(at("TO", 0.0, 0.0, 1200.0), TpType.TAKEOFF, 400.0),
                TaskPoint(at("SSS", 0.0, 0.0), TpType.SSS, 3000.0),
                TaskPoint(at("TP1", 10.0, 0.0), TpType.TURNPOINT, 1000.0),
                TaskPoint(at("ESS", 10.0, 10.0), TpType.ESS, 1000.0),
                TaskPoint(at("GOAL", 10.0, 12.0, 500.0), TpType.GOAL, 400.0),
            ),
            sssDirection = SssDirection.EXIT,
            startGates = listOf(12 * 3600),
        )
        val nav = TaskNavigator(task)
        val day = 1_731_542_400_000L // 2024-11-14 00:00Z
        var t = day + (11 * 3600 + 59 * 60) * 1000L // 11:59Z, gate not open yet
        fun fixAt(eKm: Double, nKm: Double): Fix {
            val w = at("", eKm, nKm)
            return Fix(t, w.lat, w.lon, 1500.0, 1500.0, null, 10.0, 90.0, 5f)
        }
        var s = nav.onFix(fixAt(0.5, 0.0), 1500.0)
        assertEquals(1, s.nextIndex)
        assertEquals(60, s.startCountdown)
        // Leave the start cylinder BEFORE the gate: no start
        t += 20_000; nav.onFix(fixAt(2.0, 0.0), 1500.0)   // 11:59:20
        t += 20_000; s = nav.onFix(fixAt(4.0, 0.0), 1500.0) // 11:59:40, exits early
        assertTrue("early exit must not start", !s.started)
        // Back inside, then exit after 12:00
        t += 60_000; nav.onFix(fixAt(2.0, 0.0), 1500.0)
        t += 10_000; s = nav.onFix(fixAt(3.5, 0.0), 1500.0)
        assertTrue("should have started", s.started)
        assertEquals(2, s.nextIndex)
        // Distance to goal along the optimised route ≈ (10-1) - 3.5 + 10 - 1 + 1 ... just sanity-check range
        assertTrue("dist ${s.distanceToGoal}", s.distanceToGoal in 14_000.0..18_000.0)
        assertNotNull(s.requiredGlideGoal)
        // Fly into TP1, then ESS, then goal
        var e = 3.5
        while (e < 9.5) { e += 0.5; t += 20_000; s = nav.onFix(fixAt(e, 0.0), 1400.0) }
        assertEquals(3, s.nextIndex)
        var n = 0.0
        while (n < 9.5) { n += 0.5; t += 20_000; s = nav.onFix(fixAt(10.0, n), 1200.0) }
        assertTrue(s.essReached)
        assertEquals(4, s.nextIndex)
        while (n < 11.8) { n += 0.2; t += 10_000; s = nav.onFix(fixAt(10.0, n), 900.0) }
        assertTrue(s.goalReached)
        assertNotNull(s.speedSectionSeconds)
        // race start: speed section measured from the 12:00 gate
        assertTrue(s.speedSectionSeconds!! > 600)
    }

    // ---------- airspace ----------

    private val openAir = """
        * Test file
        AC R
        AN TEST DANGER
        AL GND
        AH FL95
        DP 46:00:00 N 008:00:00 E
        DP 46:00:00 N 008:10:00 E
        DP 46:10:00 N 008:10:00 E
        DP 46:10:00 N 008:00:00 E

        AC D
        AN CTR CIRCLE
        AL 1500ft AMSL
        AH 4500 ft
        V X=46:30:00 N 008:30:00 E
        DC 5

        AC C
        AN ARC TEST
        AL 1000m
        AH UNL
        V X=47:00:00 N 009:00:00 E
        V D=+
        DA 10,0,90
        DP 47:00:00 N 009:00:00 E
    """.trimIndent()

    @Test fun parsesOpenAirAndWarns() {
        val list = OpenAir.parse(openAir)
        assertEquals(3, list.size)
        assertEquals("R", list[0].cls)
        assertEquals(AltRef.FL, list[0].ceiling.ref)
        assertEquals(95 * 100 * 0.3048, list[0].ceiling.meters(0.0), 0.1)
        assertEquals(1500 * 0.3048, list[1].floor.meters(0.0), 0.1)
        // circle of 5 NM ≈ 9260 m radius
        val ctr = list[1]
        val edgeDist = ctr.distanceToEdge(46.5, 8.5)
        assertEquals(9260.0, edgeDist, 150.0)
        assertTrue(ctr.containsHorizontally(46.5, 8.55))
        assertTrue(list[2].polygon.size > 10)

        // Inside the danger area
        val w1 = AirspaceChecker.check(list, 46.05, 8.05, 1500.0, 0.0)
        assertEquals(AirspaceAlert.INSIDE, w1.first().alert)
        // 300 m outside its west edge → NEAR
        val westLon = 8.0 - 300 / (111_195.0 * cos(Math.toRadians(46.05)))
        val w2 = AirspaceChecker.check(list, 46.05, westLon, 1500.0, 0.0)
        assertEquals(AirspaceAlert.NEAR, w2.first().alert)
        assertEquals(300.0, w2.first().horizontal, 20.0)
        // Under the CTR, 60 m below its floor → BELOW
        val w3 = AirspaceChecker.check(list, 46.5, 8.5, 1500 * 0.3048 - 60, 0.0)
        assertEquals(AirspaceAlert.BELOW, w3.first().alert)
        // Far away → nothing
        assertTrue(AirspaceChecker.check(list, 45.0, 7.0, 1000.0, 0.0).isEmpty())
    }

    @Test fun jsonParsesAndWrites() {
        val v = Json.parse("""{"a":[1,2.5,"x\"y",true,null],"b":{"c":-3e2}}""").obj()
        assertEquals(2.5, v["a"].arr()[1].dbl()!!, 0.0)
        assertEquals("x\"y", v["a"].arr()[2])
        assertEquals(-300.0, v["b"].obj()["c"].dbl()!!, 0.0)
        assertEquals("""{"a":[1,2.5,"x\"y",true,null],"b":{"c":-300}}""", Json.stringify(v))
        assertTrue(abs(0.0) == 0.0)
    }
}

class Phase2bTest {
    @Test fun decodesXctrackQrV2() {
        // Reference vector from go-xctrack's tests: D01 at lon 2, lat 1, alt 3, radius 1; ENTER, RACE, goal LINE
        val qr = """XCTSK:{"taskType":"CLASSIC","version":2,"t":[{"z":"_seK_ibEEA","n":"D01"}],"to":"04:05:06Z","tc":"07:08:09Z","s":{"g":["01:02:03Z"],"d":1,"t":1},"g":{"t":1},"e":0}"""
        val t = XctskQr.parseAny(qr)
        assertEquals(1, t.points.size)
        val w = t.points[0].waypoint
        assertEquals("D01", w.name)
        assertEquals(1.0, w.lat, 1e-9); assertEquals(2.0, w.lon, 1e-9)
        assertEquals(3.0, w.elevation, 0.0); assertEquals(1.0, t.points[0].radius, 0.0)
        assertEquals(SssDirection.ENTER, t.sssDirection)
        assertEquals(GoalType.LINE, t.goalType)
        assertEquals(listOf(3723), t.startGates)
        assertEquals(4 * 3600 + 5 * 60 + 6, t.takeoffOpen)
        assertEquals("_seK_ibEEA", XctskQr.encodeZ(2.0, 1.0, 3, 1))
    }

    @Test fun qrRoundTripIncludingCompressed() {
        val task = Task(
            points = listOf(
                TaskPoint(Waypoint("Launch", 17.9203, 73.8050, 1290.0), TpType.TAKEOFF, 400.0),
                TaskPoint(Waypoint("Start", 17.9203, 73.8050, 1290.0), TpType.SSS, 3000.0),
                TaskPoint(Waypoint("Dhom-W", 17.97, -73.77, 760.0), TpType.TURNPOINT, 1000.0),
                TaskPoint(Waypoint("ESS", 17.99, 73.70, 700.0), TpType.ESS, 2000.0),
                TaskPoint(Waypoint("Goal", 17.995, 73.69, 690.0), TpType.GOAL, 400.0),
            ),
            sssDirection = SssDirection.EXIT, startGates = listOf(6 * 3600 + 30 * 60),
            goalType = GoalType.CYLINDER, deadline = 11 * 3600,
        )
        for (qr in listOf(XctskQr.toQr(task), XctskQr.toQrZ(task))) {
            val back = XctskQr.parseAny(qr)
            assertEquals(task.points.map { it.waypoint.name }, back.points.map { it.waypoint.name })
            assertEquals(TpType.TAKEOFF, back.points[0].type)
            assertEquals(TpType.SSS, back.points[1].type)
            assertEquals(TpType.ESS, back.points[3].type)
            assertEquals(-73.77, back.points[2].waypoint.lon, 1e-5)
            assertEquals(3000.0, back.points[1].radius, 0.0)
            assertEquals(task.startGates, back.startGates)
            assertEquals(task.deadline, back.deadline)
            assertEquals(SssDirection.EXIT, back.sssDirection)
        }
        // A v1 JSON still goes through parseAny
        assertEquals(5, XctskQr.parseAny(Xctsk.write(task)).points.size)
    }

    @Test fun terrainTileMaths() {
        assertEquals(0.0, TerrainMath.decode(128, 0, 0), 0.0)
        assertEquals(1290.0, TerrainMath.decode(133, 10, 0), 0.0)
        assertEquals(-10.0, TerrainMath.decode(127, 246, 0), 0.0)
        val p = TerrainMath.locate(17.92, 73.805)
        assertEquals(12, p.key.z)
        // tile x for lon 73.805 at z12 = floor((73.805+180)/360*4096) = 2887
        assertEquals(2887, p.key.x)
        assertTrue(TerrainMath.tileLat(p.key.y, 12) >= 17.92 && TerrainMath.tileLat(p.key.y + 1, 12) <= 17.92)
        assertTrue(p.fx in 0.0..1.0 && p.fy in 0.0..1.0)
        val tiles = TerrainMath.tilesFor(17.8, 73.7, 18.0, 73.9)
        assertTrue(tiles.size in 4..16)
    }

    @Test fun unitsFormat() {
        Units.alt = AltUnit.FT; Units.vario = VarioUnit.FPM; Units.speed = SpeedUnit.KT; Units.dist = DistUnit.MI
        assertEquals("3281", Units.alt(1000.0))
        assertEquals("+394", Units.vario(2.0))
        assertEquals("19", Units.speed(10.0))
        assertEquals("6.2", Units.dist(10_000.0))
        Units.alt = AltUnit.M; Units.vario = VarioUnit.MS; Units.speed = SpeedUnit.KMH; Units.dist = DistUnit.KM
        assertEquals("+1.5", Units.vario(1.5))
    }

    @Test fun aglAndArrivalAndAirspaceFilter() {
        val fc = FlightComputer()
        fc.ground = GroundElevation { _, _ -> 700.0 }
        fc.airspace = OpenAir.parse("AC E\nAN EAST\nAL GND\nAH FL95\nDP 18:00:00 N 073:00:00 E\nDP 18:00:00 N 074:00:00 E\nDP 17:00:00 N 074:00:00 E\nDP 17:00:00 N 073:00:00 E\n")
        fc.onFix(Fix(1000, 17.5, 73.5, 1200.0, 1200.0, null, 0.0, 0.0, 4f))
        assertEquals(500.0, fc.data.agl!!, 0.01)
        assertTrue("class E not warned by default", fc.data.airspaceWarnings.isEmpty())
        fc.airspaceClasses = setOf("E")
        fc.onFix(Fix(2000, 17.5, 73.5, 1200.0, 1200.0, null, 0.0, 0.0, 4f))
        assertTrue("no airspace warnings on the ground", fc.data.airspaceWarnings.isEmpty())
        fc.forceTakeoff(2000)
        fc.onFix(Fix(3000, 17.5, 73.5, 1200.0, 1200.0, null, 0.0, 0.0, 4f))
        assertEquals(AirspaceAlert.INSIDE, fc.data.airspaceWarnings.first().alert)
        // arrival: 7 km to a goal at 700 m from 1200 m at L/D 7 → 1200 - 700 - 1000 = -500 m
        fc.taskNavigator = TaskNavigator(Task(listOf(
            TaskPoint(Waypoint("A", 17.5, 73.5, 1200.0), TpType.TURNPOINT, 0.0),
            TaskPoint(Waypoint("G", 17.5 + 7000 / 111_195.0, 73.5, 700.0), TpType.GOAL, 0.0),
        )))
        fc.onFix(Fix(3000, 17.5, 73.5, 1200.0, 1200.0, null, 0.0, 0.0, 4f))
        assertTrue(fc.data.task.active)
        assertEquals(-500.0, fc.data.arrivalGoal!!, 15.0)
    }
}

class Phase3Test {
    private fun withCs(body: String): String = "$" + body + "*" + "%02X".format(body.fold(0) { a, c -> a xor c.code })

    @Test fun parsesVarioSentences() {
        val lk = Nmea.parse(withCs("LK8EX1,95312,99999,123,22,1085,"))!!
        assertEquals(953.12, lk.pressureHpa!!, 1e-9)
        assertEquals(1.23, lk.vario!!, 1e-9)
        assertEquals(85, lk.batteryPercent)
        // bad checksum is rejected
        assertTrue(Nmea.parse("\$LK8EX1,95312,99999,123,22,1085,*00") == null)
        // no pressure → only vario
        val lk2 = Nmea.parse("\$LK8EX1,999999,1200,-250,22,999")!!
        assertTrue(lk2.pressureHpa == null); assertEquals(-2.5, lk2.vario!!, 1e-9); assertEquals(1200.0, lk2.altitude!!, 0.0)

        assertEquals(97466.0 / 100, Nmea.parse("PRS 17CBA")!!.pressureHpa!!, 1e-9)

        val pov = Nmea.parse("\$POV,P,1013.25,E,1.5,T,21.3")!!
        assertEquals(1013.25, pov.pressureHpa!!, 1e-9); assertEquals(1.5, pov.vario!!, 1e-9)

        val tas = Nmea.parse("\$PTAS1,230,220,05280,050")!!
        assertEquals(3.0 * 0.514444, tas.vario!!, 1e-6)
        assertEquals((5280 - 2000) * 0.3048, tas.altitude!!, 1e-6)

        val xc = Nmea.parse("\$XCTRC,2015,8,11,16,33,26,72,48.62825,8.104885,129.4,0.01,322.76,-0.05,,,,997.79,77")!!
        assertEquals(997.79, xc.pressureHpa!!, 1e-9); assertEquals(-0.05, xc.vario!!, 1e-9); assertEquals(77, xc.batteryPercent)

        assertTrue(Nmea.parse("\$GPGGA,123519,4807.038,N") == null)
    }

    @Test fun assemblesBlePackets() {
        val lines = ArrayList<String>()
        val a = LineAssembler { lines += it }
        val text = "\$LK8EX1,95312,99999,123,22,1085,*XX\r\n\$LK8EX1,95310"
        text.toByteArray().toList().chunked(20).forEach { a.feed(it.toByteArray()) }
        a.feed(",99999,120,22,1085,*YY\n".toByteArray())
        assertEquals(2, lines.size)
        assertTrue(lines[1].startsWith("\$LK8EX1,95310,99999,120"))
    }
}

class FaiTest {
    @Test fun faiRuleAndSectors() {
        assertTrue(FaiAssistant.isFai(10.0, 10.0, 10.0))
        assertTrue(!FaiAssistant.isFai(10.0, 10.0, 2.0))
        assertTrue(FaiAssistant.isFai(29.0, 35.5, 35.5))
        val sec = FaiAssistant.sectorsLocal(10_000.0)
        assertEquals(2, sec.size)
        // The apex of an equilateral triangle on A–B lies inside the upper sector
        val apex = 5_000.0 to 8_660.0
        val up = Airspace("x", "x", AltLimit(0.0, AltRef.GND), AltLimit(0.0, AltRef.UNL), sec[0].map { it.second to it.first })
        assertTrue(up.containsHorizontally(apex.second, apex.first))
    }

    @Test fun faiLiveGuidance() {
        // A at origin, B 10 km east; pilot at the equilateral apex 10 km away → FAI ~30 km
        val lat0 = 18.0; val lon0 = 73.8
        fun at(eKm: Double, nKm: Double) = (lat0 + nKm * 1000 / 111_195.0) to (lon0 + eKm * 1000 / (111_195.0 * Math.cos(Math.toRadians(lat0))))
        val b = at(10.0, 0.0); val p = at(5.0, 8.66)
        val st = FaiAssistant.compute(lat0, lon0, b.first, b.second, p.first, p.second)
        assertTrue(st.inSector)
        assertEquals(30_000.0, st.triangleIfClosed, 150.0)
        assertEquals(10_000.0, st.closingDistance, 60.0)
        // pilot near B → not FAI, positive distance to sector
        val q = at(9.0, 0.5)
        val st2 = FaiAssistant.compute(lat0, lon0, b.first, b.second, q.first, q.second, st.sectors)
        assertTrue(!st2.inSector)
        assertTrue(st2.distanceToSector > 1000)
    }
}

class IgcReaderTest {
    @Test fun readsBackWhatWeWrite() {
        val sw = java.io.StringWriter()
        val w = IgcWriter(sw, IgcHeader(pilot = "Altaf", gliderType = "Rush 6"))
        val t0 = 1_731_580_000_000L
        for (i in 0 until 60) w.writeFix(Fix(t0 + i * 1000L, 18.5 + i * 1e-4, 73.8, 1000.0 + i, 1000.0 + i, 1200.0 + 2 * i, 8.0, 0.0, 5f))
        w.close()
        val tr = IgcReader.parse(sw.toString())
        assertEquals("Altaf", tr.pilot)
        assertEquals(60, tr.points.size)
        assertEquals(t0, tr.points[0].timeMs)
        assertEquals(18.5 + 59e-4, tr.points[59].lat, 2e-5)
        assertEquals(1200 + 2 * 59, tr.points[59].pressureAlt)
        // climbs 2 m/s by pressure altitude
        assertEquals(2.0, tr.climbRates()[30], 0.05)
    }
}

class FusionVarioTest {
    /** Lift starts at t=5 s: climb ramps to 3 m/s over 0.5 s. Baro is noisy and lags 0.4 s (phone filtering). */
    @Test fun accelFusionReactsMuchFaster() {
        val rnd = java.util.Random(7)
        val fusion = FusionVario()
        val baroOnly = KalmanVario()
        fun climbAt(t: Double) = if (t < 5) 0.0 else minOf(3.0, (t - 5) / 0.5 * 3.0)
        fun accelAt(t: Double) = if (t >= 5 && t < 5.5) 6.0 else 0.0
        fun altAt(t: Double): Double { // integral of climb
            if (t < 5) return 1000.0
            val r = minOf(t, 5.5) - 5
            return 1000.0 + 3.0 * r * r + (if (t > 5.5) 3.0 * (t - 5.5) else 0.0) // ramp: ∫6t dt = 3t²
        }
        var tFusion = -1.0; var tBaro = -1.0
        var t = 0.0
        var nextBaro = 0.0
        while (t < 12) {
            val ms = (t * 1000).toLong()
            fusion.onAccel(accelAt(t) + rnd.nextGaussian() * 0.15 + 0.08 /* bias */, ms)
            if (t >= nextBaro) {
                val lagged = altAt(maxOf(0.0, t - 0.4)) + rnd.nextGaussian() * 0.35
                fusion.onBaro(lagged)
                baroOnly.update(lagged, ms)
                nextBaro += 0.05 // 20 Hz baro
            }
            if (t > 5 && tFusion < 0 && fusion.verticalSpeed > 2.0) tFusion = t - 5
            if (t > 5 && tBaro < 0 && baroOnly.verticalSpeed > 2.0) tBaro = t - 5
            t += 0.01 // 100 Hz accel
        }
        assertTrue("fusion reached 2 m/s after $tFusion s", tFusion in 0.0..0.6)
        assertTrue("baro-only $tBaro s should be slower than fusion $tFusion s", tBaro > tFusion + 0.4)
        assertEquals(3.0, fusion.verticalSpeed, 0.4)
    }

    @Test fun staysQuietWhenStill() {
        val rnd = java.util.Random(3)
        val f = FusionVario()
        var maxAbs = 0.0
        for (i in 0 until 3000) { // 30 s
            val ms = i * 10L
            f.onAccel(rnd.nextGaussian() * 0.2 + 0.1, ms)
            if (i % 5 == 0) f.onBaro(500.0 + rnd.nextGaussian() * 0.4)
            if (i > 500) maxAbs = maxOf(maxAbs, kotlin.math.abs(f.verticalSpeed))
        }
        assertTrue("noise on the ground was $maxAbs m/s", maxAbs < 0.35)
    }
}

class NoBaroVarioTest {
    /** Phone without barometer: lifting the phone 1 m in ~1 s must give a clear positive vario. */
    @Test fun liftingPhoneIsHeardWithGpsCorrection() {
        val rnd = java.util.Random(11)
        val f = AccelGpsVario()
        var peak = 0.0; var stillMax = 0.0
        for (i in 0 until 2000) { // 20 s at 100 Hz
            val t = i / 100.0
            // lift between 10.0 and 11.0 s: accelerate up 0.5 s, decelerate 0.5 s
            val a = when { t in 10.0..10.5 -> 4.0; t > 10.5 && t <= 11.0 -> -4.0; else -> 0.0 }
            f.onAccel(a + rnd.nextGaussian() * 0.15 + 0.05, (t * 1000).toLong())
            // GPS altitude: 1 Hz, slowly wandering error (like real GPS) plus a little jitter
            if (i % 100 == 0) f.onGpsAltitude(300.0 + (if (t > 11) 1.0 else 0.0) + 2.0 * Math.sin(t / 7.0) + rnd.nextGaussian() * 0.8, (t * 1000).toLong())
            if (t in 10.2..11.0) peak = maxOf(peak, f.verticalSpeed)
            if (t in 3.0..9.5) stillMax = maxOf(stillMax, kotlin.math.abs(f.verticalSpeed))
        }
        assertTrue("lift peak $peak m/s should be clearly audible", peak > 1.2)
        assertTrue("still noise $stillMax m/s", stillMax < 0.6)
    }
}

class FaiOptimizerTest {
    private val lat0 = 18.0; private val lon0 = 73.8
    private fun at(eKm: Double, nKm: Double) = (lat0 + nKm * 1000 / 111_195.0) to (lon0 + eKm * 1000 / (111_195.0 * Math.cos(Math.toRadians(lat0))))

    /** Fly: wander near takeoff, then an equilateral 30 km triangle, and back near the start. */
    @Test fun findsTriangleNotStartingAtTakeoff() {
        val o = FaiOptimizer()
        fun leg(from: Pair<Double, Double>, to: Pair<Double, Double>, steps: Int) {
            for (s in 1..steps) {
                val f = s.toDouble() / steps
                o.add(from.first + (to.first - from.first) * f, from.second + (to.second - from.second) * f)
            }
        }
        val takeoff = at(0.0, 0.0)
        val a = at(3.0, -4.0)            // first turnpoint is NOT takeoff
        val b = at(13.0, -4.0)
        val c = at(8.0, 4.66)
        o.add(takeoff.first, takeoff.second)
        leg(takeoff, a, 30); leg(a, b, 60); leg(b, c, 60)
        // Before closing: the "if closed now" triangle should be ~30 km with a closing gap of ~10 km
        val mid = o.compute(c.first, c.second)
        assertNotNull(mid.ifClosedNow)
        // at least the 30 km triangle (it may pick an even bigger valid one, e.g. via the takeoff point)
        assertTrue(mid.ifClosedNow!!.perimeter >= 29_000)
        assertTrue(mid.best == null || mid.best!!.perimeter < 25_000)
        // Fly back to A: now it's a closed FAI triangle of ~30 km
        leg(c, a, 60)
        val done = o.compute(a.first, a.second)
        assertNotNull(done.best)
        assertTrue(done.best!!.perimeter >= 29_000)
        val t = done.best!!
        fun dk(p: FaiOptimizer.P, q: FaiOptimizer.P) = Geo.distance(p.lat, p.lon, q.lat, q.lon)
        assertTrue(FaiAssistant.isFai(dk(t.a, t.b), dk(t.b, t.c), dk(t.c, t.a)))
        assertTrue(done.best!!.closingGap <= 0.2 * done.best!!.perimeter)
    }

    @Test fun staysFastWithLongTracks() {
        val o = FaiOptimizer()
        val rnd = java.util.Random(5)
        var lat = lat0; var lon = lon0
        repeat(6 * 3600) { lat += (rnd.nextDouble() - 0.4) * 1e-4; lon += (rnd.nextDouble() - 0.5) * 1e-4; o.add(lat, lon) }
        assertTrue(o.size <= 160)
        val t0 = System.nanoTime()
        o.compute(lat, lon)
        val ms = (System.nanoTime() - t0) / 1e6
        assertTrue("took $ms ms", ms < 1500)
    }
}

class LiveTrack24Test {
    @Test fun tokenMatchesPublishedTestVector() {
        assertEquals("xjFqBpRZR2trZltB5C2pRg", LiveTrack24.token("thisIsMyPass", 605419896L, "This-Is-An-App-Secret"))
        assertEquals(1234L, LiveTrack24.parseUserId("0;OK\n1234\n"))
        // the doc's example track URL: privacy 0, profile 99, packet 1, with track info on packet 1 only
        val u = LiveTrack24.trackUrl("WhudO", "1.0.3", "unique_device_id", 605419896L, 11401L, "TOKEN", 1, 1387259187L,
            40.62302, 22.96950, 89, 34, 145, privacy = 0, info = "16:Gradient%20Avax%20SR23:Lenovo%20P780")
        assertEquals("https://t2.livetrack24.com/api/t/lt/track/WhudO/1.0.3/unique_device_id/605419896/11401/TOKEN/0/99/1/1387259187/40.62302/22.96950/89/34/145/16:Gradient%20Avax%20SR23:Lenovo%20P780", u)
        assertTrue(!LiveTrack24.trackUrl("k", "v", "d", 1, 2, "t", 2, 3, 0.0, 0.0, 0, 0, 0, 1, "x").endsWith("/x"))
        assertEquals("1:Niviuk%20Artik%20R:Xiaomi%2023090RA98I", LiveTrack24.trackInfo("Niviuk Artik R", "Xiaomi 23090RA98I"))
        assertTrue(LiveTrack24.trackEndUrl("k", "v", "d", 1, 2, "t", 5, 2).endsWith("/2/99/5/0/1"))
        assertTrue(LiveTrack24.parseUserId("22;Wrong password") == null)
        val sid = LiveTrack24.newSessionId()
        assertTrue(sid in 0x80000000L..0xFFFFFFFFL)
    }
}

class SkyLinesTest {
    @Test fun packetLayoutAndCrc() {
        assertEquals(0x31C3, SkyLines.crc16("123456789".toByteArray())) // XModem check value
        assertEquals(0xABCDEF12L, SkyLines.parseKey("ABCDEF12"))
        val p = SkyLines.fixPacket(0xABCDEF12L, 45_296_000, 18.5, 73.8, 270.0, 10.0, 1234.0, 1.5)
        assertEquals(48, p.size)
        val bb = java.nio.ByteBuffer.wrap(p)
        assertEquals(0x5df4b67b, bb.getInt(0))
        assertEquals(3, bb.getShort(6).toInt())
        assertEquals(0xABCDEF12L, bb.getLong(8))
        assertEquals(45_296_000, bb.getInt(20))
        assertEquals(18_500_000, bb.getInt(24)); assertEquals(73_800_000, bb.getInt(28))
        assertEquals(270, bb.getShort(36).toInt()); assertEquals(160, bb.getShort(38).toInt())
        assertEquals(1234, bb.getShort(42).toInt()); assertEquals(384, bb.getShort(44).toInt())
        // CRC: recomputing over the packet with the CRC field zeroed gives the stored value
        val stored = bb.getShort(4).toInt() and 0xffff
        val zeroed = p.copyOf().also { it[4] = 0; it[5] = 0 }
        assertEquals(stored, SkyLines.crc16(zeroed))
    }
}

class ThermalSimTest {
    @Test fun demoFlightCirclesAndClimbs() {
        val sim = ThermalSim(32.05, 76.71, 2400.0)
        val fc = FlightComputer()
        var t = 1_700_000_000_000L
        var circlingFixes = 0; var maxAlt = 0.0; var wind: Wind? = null
        var s = sim.step(0.1)
        fc.onFix(Fix(t, s.lat, s.lon, s.altitude, s.altitude, null, s.groundSpeed, s.track, 4f))
        fc.forceTakeoff(t)
        repeat(9000) { i -> // 15 minutes at 10 Hz
            s = sim.step(0.1); t += 100
            fc.onPressure(1013.25 * Math.pow(1 - s.altitude / 44330.0, 5.255), t)
            if (i % 10 == 9) {
                fc.onFix(Fix(t, s.lat, s.lon, s.altitude, s.altitude, null, s.groundSpeed, s.track, 4f))
                if (fc.data.thermal.circling) circlingFixes++
                maxAlt = maxOf(maxAlt, fc.data.altitude)
                fc.data.wind?.let { wind = it }
            }
        }
        assertTrue("circled: $circlingFixes s", circlingFixes > 200)
        assertTrue("climbed to $maxAlt", maxAlt > 2700)
        assertNotNull(wind)
        val w = wind!!
        assertTrue("wind ${w.east},${w.north}", abs(w.east - 2.8) < 1.5 && abs(w.north - 1.0) < 1.5)
    }
}

class OfflineAreaTest {
    @Test fun aroundAndTaskBoxes() {
        val b = OfflineArea.around(32.05, 76.71, 50.0)
        assertTrue(abs(b.widthKm - 100) < 1 && abs(b.heightKm - 100) < 1)
        assertTrue(b.contains(32.05, 76.71))
        val t = Task(listOf(
            TaskPoint(Waypoint("A", 32.0, 76.7), radius = 1000.0),
            TaskPoint(Waypoint("B", 32.3, 77.1), radius = 2000.0)))
        val tb = OfflineArea.forTask(t, 20.0)!!
        assertTrue(tb.contains(32.0, 76.7) && tb.contains(32.3, 77.1))
        assertTrue(tb.north > 32.3 + 0.19 && tb.west < 76.7 - 0.2)
        // one z0 tile, four z1 tiles for the whole world
        assertEquals(5L, OfflineArea.tileCount(GeoBox(-80.0, -179.0, 80.0, 179.0), 0, 1))
        val mb = OfflineArea.estimateMb(b)
        assertTrue("estimate $mb", mb in 20.0..400.0)
        assertEquals("Bir · 100 km", OfflineArea.name(b, listOf(Waypoint("Bir", 32.04, 76.72))))
    }
}

class PmTilesTest {
    @Test fun readsTilesRunsAndLeafDirectories() {
        val url = javaClass.classLoader!!.getResource("test.pmtiles")
        val file = java.io.File(url!!.toURI())
        PmTiles(file).use { p ->
            assertEquals(0, p.header.minZoom); assertEquals(7, p.header.maxZoom)
            assertTrue(abs(p.header.minLon - 73.0) < 1e-6 && abs(p.header.maxLat - 19.0) < 1e-6)
            var checked = 0
            for (z in 0..7) { val n = 1 shl z
                for (x in 0 until n) for (y in 0 until n) {
                    val got = p.tile(z, x, y)
                    val want = if (z <= 3) "same" else "$z/$x/$y" + "#".repeat((x * 7919 + y * 104729 + z) % 37)
                    assertEquals(want, got?.toString(Charsets.US_ASCII)); checked++
                }
            }
            assertEquals(21845, checked)
            assertEquals(null, p.tile(8, 0, 0))
        }
        // tile ids match the spec's examples
        assertEquals(0L, PmTiles.tileId(0, 0, 0)); assertEquals(1L, PmTiles.tileId(1, 0, 0))
        assertEquals(2L, PmTiles.tileId(1, 0, 1)); assertEquals(3L, PmTiles.tileId(1, 1, 1)); assertEquals(4L, PmTiles.tileId(1, 1, 0))
    }
}

class TileCenterTest {
    @Test fun centreRoundTrips() {
        val p = TerrainMath.locate(32.05, 76.71)
        val (la, lo) = TerrainMath.tileCenter(p.key)
        assertEquals(p.key, TerrainMath.locate(la, lo).key)
    }
}

class GoToTest {
    @Test fun distanceBearingAndArrival() {
        val fc = FlightComputer()
        fc.arrivalGlide = 8.0
        fc.goTo = Waypoint("LZ", 32.0, 76.80, elevation = 1300.0)
        // 0.1° west of the target at 2300 m, flying
        fc.onFix(Fix(1_000L, 32.0, 76.70, 2300.0, 2300.0, null, 10.0, 90.0, 4f))
        val g = fc.data.goTo!!
        assertEquals("LZ", g.name)
        assertTrue("dist ${g.distance}", abs(g.distance - 9_430) < 100)
        assertTrue("brg ${g.bearing}", abs(g.bearing - 90) < 1)
        assertTrue("arr ${g.arrival}", abs(g.arrival!! - (2300 - 1300 - g.distance / 8)) < 1)
        assertTrue(abs(g.requiredGlide!! - g.distance / 1000) < 0.01)
        assertFalse(g.arrived)
        fc.goTo = null
        assertNull(fc.data.goTo)
    }
}

class UtmWaypointTest {
    @Test fun readsGpsDumpFormatUtm() {
        val text = java.io.File(javaClass.classLoader!!.getResource("panchgani_utm.wpt")!!.toURI()).readText()
        val list = WaypointParser.parse("panchgani-paragliding-open_2024UTM.wpt", text)
        assertEquals(58, list.size)
        val boat = list.first { it.name == "L01" }
        // reference values from PROJ (EPSG:32643 -> WGS84)
        assertEquals(17.97152790, boat.lat, 1e-6)
        assertEquals(73.80747026, boat.lon, 1e-6)
        assertEquals(740.0, boat.elevation, 0.0)
        assertEquals("L01-Boat Club LZ", boat.description)
        val f07 = list.first { it.name == "F07" }
        assertEquals(17.93777765, f07.lat, 1e-6)
        assertEquals(73.03500161, f07.lon, 1e-6)
    }
}

class OziWaypointTest {
    @Test fun readsOziExplorerFile() {
        val text = java.io.File(javaClass.classLoader!!.getResource("panchgani_ozi.wpt")!!.toURI()).readText()
        val list = WaypointParser.parse("panchgani-paragliding-open-2024.FS.wpt", text)
        assertEquals(58, list.size)
        val boat = list.first { it.name == "L01" }
        assertEquals(17.971528, boat.lat, 1e-6)
        assertEquals(73.807472, boat.lon, 1e-6)
        assertEquals(2428 * 0.3048, boat.elevation, 0.01)   // Ozi heights are feet: 2428 ft = 740 m
        assertEquals("L01-Boat Club LZ", boat.description)
        // same points as the UTM version of this file
        val utm = WaypointParser.parse("x.wpt", java.io.File(javaClass.classLoader!!.getResource("panchgani_utm.wpt")!!.toURI()).readText())
        val u = utm.first { it.name == "L01" }
        assertTrue(Geo.distance(boat.lat, boat.lon, u.lat, u.lon) < 2.0)
    }
}

class Kk7Test {
    @Test fun seasonsTimesAndUrls() {
        assertEquals("jan", Kk7.seasonFor(12)); assertEquals("apr", Kk7.seasonFor(4)); assertEquals("oct", Kk7.seasonFor(11))
        // Panchgani, 15 Nov: sunrise ~06:45 IST = ~01:15 UTC
        val rise = Kk7.sunriseUtcHours(17.92, 73.80, 319)!!
        assertTrue("sunrise $rise", abs(rise - 1.25) < 0.2)
        // 13:30 IST = 08:00 UTC -> ~6.75 h after sunrise -> midday map
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, 10, 15, 8, 0) }
        assertEquals("oct" to "07", Kk7.resolve("auto", "auto", 17.92, 73.80, cal.timeInMillis))
        assertEquals("https://thermal.kk7.ch/tiles/skyways_all_04/{z}/{x}/{y}.png?src=skynav.co.in",
            Kk7.tileUrl(Kk7.Layer.SKYWAYS, "all", "04"))
    }
}

class Kk7NightTest {
    @Test fun eveningUsesWholeDay() {
        // 21:36 IST = 16:06 UTC, ~15 h after sunrise at Panchgani
        val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, 10, 15, 16, 6) }
        assertEquals("oct" to "all", Kk7.resolve("auto", "auto", 17.92, 73.80, cal.timeInMillis))
    }
}

class StartWindowTest {
    @Test fun openFromGateUntilDeadline() {
        val wp = Waypoint("A", 18.0, 73.8)
        // 12:00–18:00 IST = 06:30–12:30 UTC
        val t = Task(listOf(TaskPoint(wp, radius = 3000.0, type = TpType.SSS), TaskPoint(wp, radius = 400.0, type = TpType.GOAL)),
            startGates = listOf(23_400), deadline = 45_000)
        assertEquals(false, t.startWindowOpen(20_000))   // 11:03 IST: before the start
        assertEquals(true, t.startWindowOpen(30_000))    // 13:50 IST: open
        assertEquals(false, t.startWindowOpen(59_700))   // 22:05 IST: after the deadline
        assertNull(t.copy(startGates = emptyList()).startWindowOpen(30_000))
        // window across UTC midnight (e.g. 22:00–02:00 UTC)
        val night = t.copy(startGates = listOf(79_200), deadline = 7_200)
        assertEquals(true, night.startWindowOpen(3_600)); assertEquals(false, night.startWindowOpen(50_000))
    }
}

class TakeoffApproachTest {
    @Test fun navigatesToTakeoffUntilInsideIt() {
        val takeoff = Waypoint("TO", 17.94, 73.81)
        val sss = Waypoint("SSS", 17.94, 73.90)
        val goal = Waypoint("GOAL", 17.94, 74.10)
        val t = Task(listOf(TaskPoint(takeoff, TpType.TAKEOFF, 400.0), TaskPoint(sss, TpType.SSS, 3000.0), TaskPoint(goal, TpType.GOAL, 400.0)))
        val nav = TaskNavigator(t)
        fun at(lat: Double, lon: Double, ms: Long) = nav.onFix(Fix(ms, lat, lon, 600.0, 600.0, null, 0.0, 0.0, 5f), 600.0)
        // at home, 10 km from takeoff: aim for takeoff
        var s = at(17.85, 73.81, 1_000)
        assertEquals(0, s.nextIndex); assertEquals("TO", s.nextName)
        assertTrue("dist ${s.distanceToNext}", abs(s.distanceToNext - (10_010 - 400)) < 200)
        // on launch: switch to the start
        s = at(17.9401, 73.8101, 2_000)
        assertEquals(1, s.nextIndex)
        // walking away again doesn't switch back
        s = at(17.85, 73.81, 3_000)
        assertEquals(1, s.nextIndex)
    }
}

class TakeoffArrivalTest {
    @Test fun greenWhenTakeoffIsWithinGlide() {
        val fc = FlightComputer()
        fc.arrivalGlide = 7.0
        var t = 0L
        fun fix(lat: Double, alt: Double) { t += 1000; fc.onFix(Fix(t, lat, 73.80, alt, alt, null, 0.0, 0.0, 4f)) }
        repeat(3) { fix(17.94, 1200.0) }                 // on launch, 1200 m
        assertNull(fc.data.takeoffArrival)               // not flying yet
        fc.forceTakeoff(t)
        fix(17.94, 1200.0)
        fix(17.94 + 2_000 / 111_195.0, 1500.0)           // 2 km away at 1500 m
        val a = fc.data.takeoffArrival!!
        assertTrue("arrival $a", abs(a - (300 - 2000 / 7.0)) < 3)   // ~ +14 m: just makes it
        fix(17.94 + 4_000 / 111_195.0, 1400.0)           // 4 km away at 1400 m: can't get back
        assertTrue(fc.data.takeoffArrival!! < 0)
    }
}

class XcDistanceTest {
    @org.junit.Test fun outAndReturnCountsBothLegs() {
        val o = FaiOptimizer()
        // fly 10 km north, then 10 km back south (spacing 150 m)
        for (i in 0..100) o.add(46.0 + i * 0.0009, 8.0)
        for (i in 100 downTo 0) o.add(46.0 + i * 0.0009, 8.0)
        val d = o.freeDistance(46.0, 8.0)
        org.junit.Assert.assertTrue("got $d", d > 19_500 && d < 20_500)
    }
    @org.junit.Test fun zigzagUsesAtMostThreeTurnpoints() {
        val o = FaiOptimizer()
        // 4 out-and-back legs of 5 km: 3 turnpoints capture 4 legs ≈ 20.4 km; the 5th leg would need a 4th TP
        var lat = 46.0
        for (leg in 0 until 5) for (i in 0..50) { lat += if (leg % 2 == 0) 0.0009 else -0.0009; o.add(lat, 8.0) }
        val d = o.freeDistance(lat, 8.0)
        org.junit.Assert.assertTrue("got $d", d > 19_500 && d < 21_000)
    }
}

class TakeoffDetectionTest {
    private fun fix(t: Long, lat: Double, lon: Double, speed: Double, acc: Float = 5f) =
        Fix(t, lat, lon, 600.0, 600.0, null, speed, 0.0, acc)

    @org.junit.Test fun gpsJumpsOnTheGroundDontStartAFlight() {
        val d = FlightDetector()
        val r = java.util.Random(1)
        var t = 0L
        repeat(600) { i ->
            t += 1000
            // phone on a table: jitter of a few metres, and every 20 s a 150 m jump with a big "speed"
            val jump = i % 20 == 0
            val lat = 18.5 + (if (jump) 0.0014 else 0.0) + r.nextGaussian() * 0.00003
            d.onFix(fix(t, lat, 73.8 + r.nextGaussian() * 0.00003, if (jump) 30.0 else r.nextDouble() * 5, 12f), r.nextGaussian() * 1.5)
        }
        org.junit.Assert.assertEquals(FlightPhase.ON_GROUND, d.phase)
    }

    @org.junit.Test fun sparseIndoorFixesDontStartAFlight() {
        val d = FlightDetector()
        // a fix every 9 s, each "fast" and 80 m apart: not continuous, so never a takeoff
        for (i in 0 until 40) d.onFix(fix(i * 9_000L, 18.5 + i * 0.0007, 73.8, 9.0, 20f), 2.0)
        org.junit.Assert.assertEquals(FlightPhase.ON_GROUND, d.phase)
    }

    @org.junit.Test fun realLaunchStartsTheFlight() {
        val d = FlightDetector()
        var change: FlightPhase? = null
        // running then flying at 9 m/s north, 1 Hz
        for (i in 0..20) { val c = d.onFix(fix(i * 1000L, 18.5 + i * 9 / 111_000.0, 73.8, 9.0), -0.5); if (c != null) change = c }
        org.junit.Assert.assertEquals(FlightPhase.FLYING, change)
        org.junit.Assert.assertEquals(0L, d.takeoffTimeMs)
    }

    @org.junit.Test fun ridgeLaunchInStrongWindUsesTheBarometer() {
        val d = FlightDetector()
        // hovering (1 m/s ground speed) and climbing 1.5 m/s
        for (i in 0..15) d.onFix(fix(i * 1000L, 18.5 + i * 1 / 111_000.0, 73.8, 1.0), 1.5, 600.0 + i * 1.5, baro = true)
        org.junit.Assert.assertEquals(FlightPhase.FLYING, d.phase)
        // same without a barometer: GPS height is not trusted
        val g = FlightDetector()
        for (i in 0..15) g.onFix(fix(i * 1000L, 18.5 + i * 1 / 111_000.0, 73.8, 1.0), 1.5, 600.0 + i * 1.5, baro = false)
        org.junit.Assert.assertEquals(FlightPhase.ON_GROUND, g.phase)
    }

    @org.junit.Test fun falseStartIsUndone() {
        val d = FlightDetector()
        // a 12 s drive across the car park (72 m), then standing still: back to the ground after 60 s
        var t = 0L
        for (i in 0..12) { t = i * 1000L; d.onFix(fix(t, 18.5 + i * 6.0 / 111_000.0, 73.8, 6.0), 0.0) }
        org.junit.Assert.assertEquals(FlightPhase.FLYING, d.phase)
        var change: FlightPhase? = null
        repeat(60) { t += 1000; d.onFix(fix(t, 18.5 + 72 / 111_000.0, 73.8, 0.2), 0.3)?.let { change = it } }
        org.junit.Assert.assertEquals(FlightPhase.ON_GROUND, change)
        org.junit.Assert.assertNull(d.takeoffTimeMs)
    }
}

class ThermalOnGroundTest {
    @org.junit.Test fun noCirclingOnTheGround() {
        val a = ThermalAssistant()
        val r = java.util.Random(2)
        var circ = false
        for (i in 0 until 120) {
            val f = Fix(i * 1000L, 18.5, 73.8, 600.0, 600.0, null, 3.5 + r.nextDouble(), (i * 25.0) % 360, 8f)
            if (a.onFix(f, 1.0, 600.0, null, flying = false).circling) circ = true
        }
        org.junit.Assert.assertFalse(circ)
    }
}

class SectorAndLandingTest {
    private fun w(n: String, lat: Double, lon: Double) = Waypoint(n, lat, lon, 0.0)
    private fun fix(t: Long, lat: Double, lon: Double, speed: Double = 9.0) = Fix(t, lat, lon, 600.0, 600.0, null, speed, 0.0, 5f)

    @org.junit.Test fun faiSectorOpensAwayFromTheCourse() {
        // A (south) -> B -> C (east): the sector at B opens to the north-west
        val t = Task(listOf(
            TaskPoint(w("A", 18.40, 73.80)), TaskPoint(w("B", 18.50, 73.80), radius = 3000.0, shape = TpShape.SECTOR),
            TaskPoint(w("C", 18.50, 73.90))))
        org.junit.Assert.assertEquals(315.0, t.sectorAxis(1)!!, 1.0)
        org.junit.Assert.assertTrue(t.inSector(1, 18.51, 73.79))   // NW of B, 1.5 km
        org.junit.Assert.assertFalse(t.inSector(1, 18.49, 73.81))  // SE of B: on the course side
        org.junit.Assert.assertFalse(t.inSector(1, 18.55, 73.75))  // NW but beyond 3 km
    }

    @org.junit.Test fun sectorIsTaggedOnEntryAndRouteGoesViaTheVertex() {
        val t = Task(listOf(
            TaskPoint(w("A", 18.40, 73.80), radius = 400.0), TaskPoint(w("B", 18.50, 73.80), radius = 3000.0, shape = TpShape.SECTOR),
            TaskPoint(w("C", 18.50, 73.90), radius = 400.0)))
        val route = TaskGeometry.optimize(t, null, null, 0)
        org.junit.Assert.assertEquals(18.50, route[1].lat, 1e-9)
        val nav = TaskNavigator(t)
        nav.onFix(fix(0, 18.40, 73.80), 1000.0)            // leave A ... (A is the first target)
        nav.onFix(fix(1000, 18.43, 73.80), 1000.0)
        // fly north past B on the course side (east of the axis): not tagged yet
        var s = nav.onFix(fix(2000, 18.495, 73.805), 1000.0)
        org.junit.Assert.assertEquals(1, s.nextIndex)
        s = nav.onFix(fix(3000, 18.505, 73.795), 1000.0)    // into the NW sector
        org.junit.Assert.assertEquals(1, s.justTagged)
        org.junit.Assert.assertEquals(2, s.nextIndex)
    }

    @org.junit.Test fun landsDespiteNoisyGpsVarioAndSpeedSpikes() {
        val d = FlightDetector()
        for (i in 0..15) d.onFix(fix(i * 1000L, 18.5 + i * 9 / 111_000.0, 73.8), -1.0, 1000.0 - i)
        org.junit.Assert.assertEquals(FlightPhase.FLYING, d.phase)
        // fly on for 3 minutes so it's not a false start
        var t = 15_000L; var lat = 18.5 + 15 * 9 / 111_000.0
        var h = 985.0   // gliding down ~1 m/s
        repeat(180) { t += 1000; lat += 9 / 111_000.0; h -= 1.0; d.onFix(fix(t, lat, 73.8), -1.0, h) }
        // landed: GPS vario noise ±1.5 m/s, speed mostly ~0.5 with an odd 3 m/s spike
        val r = java.util.Random(3)
        var change: FlightPhase? = null
        repeat(60) { k -> t += 1000
            d.onFix(fix(t, lat + r.nextGaussian() * 0.00002, 73.8, if (k % 9 == 0) 3.0 else 0.5), r.nextGaussian() * 1.5, h)?.let { change = it } }
        org.junit.Assert.assertEquals(FlightPhase.LANDED, change)
    }

    @org.junit.Test fun stoppingAtTrafficLightsIsNotALanding() {
        val d = FlightDetector()
        var t = 0L; var lat = 18.5
        var h = 1500.0   // gliding (a level trip with no terrain data is taken for a drive)
        repeat(200) { t += 1000; lat += 9 / 111_000.0; h -= 1.0; d.onFix(fix(t, lat, 73.8), 0.0, h) }
        repeat(20) { t += 1000; d.onFix(fix(t, lat, 73.8, 0.2), 0.0, h) }   // 20 s stop
        repeat(30) { t += 1000; lat += 9 / 111_000.0; h -= 1.0; d.onFix(fix(t, lat, 73.8), 0.0, h) }
        org.junit.Assert.assertEquals(FlightPhase.FLYING, d.phase)
    }

    @org.junit.Test fun noFixForFiveMinutesAfterFlyingSlowlyIsALanding() {
        val d = FlightDetector()
        var t = 0L; var lat = 18.5
        var h = 1500.0
        repeat(200) { t += 1000; lat += 9 / 111_000.0; h -= 1.0; d.onFix(fix(t, lat, 73.8), 0.0, h) }
        d.onFix(fix(t + 1000, lat, 73.8, 1.0), 0.0, h)
        org.junit.Assert.assertNull(d.onClock(t + 200_000))
        org.junit.Assert.assertEquals(FlightPhase.LANDED, d.onClock(t + 302_000))
    }
}

class QrSectorTest {
    @org.junit.Test fun sectorSurvivesAQrRoundTrip() {
        val t = Task(listOf(
            TaskPoint(Waypoint("TO", 18.40, 73.80, 600.0), TpType.TAKEOFF, 400.0),
            TaskPoint(Waypoint("S", 18.45, 73.80, 0.0), TpType.SSS, 3000.0),
            TaskPoint(Waypoint("B", 18.50, 73.80, 0.0), radius = 1000.0, shape = TpShape.SECTOR),
            TaskPoint(Waypoint("G", 18.50, 73.90, 0.0), radius = 200.0)), goalType = GoalType.LINE, startGates = listOf(6 * 3600 + 1800))
        val back = XctskQr.parseAny(XctskQr.toQr(t))
        org.junit.Assert.assertEquals(TpShape.SECTOR, back.points[2].shape)
        org.junit.Assert.assertEquals(TpShape.CYLINDER, back.points[1].shape)
        org.junit.Assert.assertEquals(TpType.TAKEOFF, back.points[0].type)
        org.junit.Assert.assertEquals(GoalType.LINE, back.goalType)
        org.junit.Assert.assertEquals(listOf(6 * 3600 + 1800), back.startGates)
    }
}

class WindFitTest {
    /** Realistic thermal circles: turn rate varies around the circle, airspeed wobbles, GPS noise, dropped fixes. */
    private fun circles(windE: Double, windN: Double, seed: Long, n: Int = 4): List<Fix> {
        val r = java.util.Random(seed)
        val out = ArrayList<Fix>()
        var hdg = 0.0; var t = 0L
        repeat(n * 22) {
            // tighter on one side of the circle (as when centring), 13–25 s per turn
            val rate = 16.0 + 7.0 * kotlin.math.sin(Math.toRadians(hdg)) + r.nextGaussian() * 2
            hdg = (hdg + rate) % 360
            val tas = 10.0 + r.nextGaussian() * 0.5
            val ve = tas * kotlin.math.sin(Math.toRadians(hdg)) + windE + r.nextGaussian() * 0.3
            val vn = tas * kotlin.math.cos(Math.toRadians(hdg)) + windN + r.nextGaussian() * 0.3
            t += 1000
            if (r.nextDouble() < 0.08) return@repeat // dropped fix
            val gs = kotlin.math.hypot(ve, vn); val trk = (Math.toDegrees(kotlin.math.atan2(ve, vn)) + 360) % 360
            out += Fix(t, 18.5, 73.8, 1200.0, 1200.0, null, gs, trk, 6f)
        }
        return out
    }

    @org.junit.Test fun fitFindsTheWindWithinHalfAMetrePerSecond() {
        var worst = 0.0
        for (seed in 1L..20L) {
            val w = WindEstimator()
            circles(4.0, -2.0, seed).forEach { w.onFix(it, true, 1200.0) }
            val est = w.wind!!
            worst = maxOf(worst, kotlin.math.hypot(est.east - 4.0, est.north + 2.0))
        }
        org.junit.Assert.assertTrue("worst error $worst m/s", worst < 0.5)
    }

    @org.junit.Test fun straightGlideGivesNoWind() {
        val w = WindEstimator()
        for (i in 0 until 300) w.onFix(Fix(i * 1000L, 18.5, 73.8, 1000.0, 1000.0, null, 10.0 + (i % 3) * 0.2, 45.0 + (i % 7), 5f), true, 1000.0)
        org.junit.Assert.assertNull(w.wind)
    }

    @org.junit.Test fun oneCircleIsAtMostQualityThree() {
        val w = WindEstimator()
        circles(3.0, 1.0, 7, n = 1).forEach { w.onFix(it, true, 1000.0) }
        w.wind?.let { org.junit.Assert.assertTrue(it.quality <= 3) }
    }
}

class ForecastTest {
    private val json = """{"latitude":17.94,"longitude":73.83,"elevation":1290.0,"hourly":{
        "time":[1795325400,1795329000,1795332600],
        "temperature_2m":[24.0,27.0,29.0],"dew_point_2m":[14.0,14.0,13.0],
        "boundary_layer_height":[800.0,1400.0,2600.0],"cloud_cover_low":[0,10,30],"cape":[0,50,200],
        "wind_speed_850hPa":[18.0,20.0,22.0],"wind_direction_850hPa":[270.0,280.0,290.0]}}"""

    @org.junit.Test fun cloudbaseAndTopAtAnHour() {
        val f = Forecast.parse(json, 0)
        val n = f.at(1795329000L * 1000)!!
        org.junit.Assert.assertEquals(1290 + 125 * 13.0, n.cloudBase!!, 0.1)     // 2915 m
        org.junit.Assert.assertEquals(1290 + 1400.0, n.thermalTop!!, 0.1)       // 2690 m
        org.junit.Assert.assertEquals(2690.0, n.usableTop!!, 0.1)              // thermals stop below base: blue
        org.junit.Assert.assertTrue(n.blue)
        org.junit.Assert.assertEquals(280.0, n.windFrom!!, 0.5)
    }

    @org.junit.Test fun interpolatesBetweenHours() {
        val f = Forecast.parse(json, 0)
        val n = f.at((1795329000L + 1800) * 1000)!!
        org.junit.Assert.assertEquals(1290 + (1400 + 2600) / 2.0, n.thermalTop!!, 0.1)
        org.junit.Assert.assertFalse(n.blue) // top 3290 above base ≈ 3040
        org.junit.Assert.assertNull(f.at((1795332600L + 7200) * 1000))
    }
}

class ForecastWindLevelTest {
    // Launch at 1290 m. 10 m wind from the west, 850 hPa (1500 m) from the north, 700 hPa (3100 m) from the east.
    private val json = """{"latitude":17.94,"longitude":73.83,"elevation":1290.0,"hourly":{
        "time":[1795329000],"temperature_2m":[27.0],"dew_point_2m":[14.0],"boundary_layer_height":[1400.0],
        "wind_speed_10m":[10.0],"wind_direction_10m":[270.0],
        "wind_speed_925hPa":[30.0],"wind_direction_925hPa":[180.0],"geopotential_height_925hPa":[780.0],
        "wind_speed_850hPa":[20.0],"wind_direction_850hPa":[0.0],"geopotential_height_850hPa":[1500.0],
        "wind_speed_700hPa":[40.0],"wind_direction_700hPa":[90.0],"geopotential_height_700hPa":[3100.0]}}"""
    private val t = 1795329000L * 1000

    @org.junit.Test fun groundUsesSurfaceWind() {
        val n = Forecast.parse(json, 0).at(t, 1290.0)!!
        org.junit.Assert.assertEquals(270.0, n.windFrom!!, 0.5)
        org.junit.Assert.assertEquals(10.0, n.windKmh!!, 0.1)
    }

    @org.junit.Test fun levelBelowGroundIsSkipped() {
        // 925 hPa (780 m) is under the 1290 m launch: never used
        val f = Forecast.parse(json, 0)
        org.junit.Assert.assertTrue(f.hours[0].winds.none { it.heightMsl < 1290 })
    }

    @org.junit.Test fun interpolatesBetweenLevels() {
        val f = Forecast.parse(json, 0)
        org.junit.Assert.assertEquals(0.0, f.at(t, 1500.0)!!.windFrom!!.let { if (it > 180) it - 360 else it }, 0.5)
        org.junit.Assert.assertEquals(90.0, f.at(t, 3100.0)!!.windFrom!!, 0.5)
        org.junit.Assert.assertEquals(90.0, f.at(t, 5000.0)!!.windFrom!!, 0.5)   // above the top level
        val mid = f.at(t, 2300.0)!!                                               // halfway N(20) → E(40)
        org.junit.Assert.assertEquals(Math.toDegrees(Math.atan2(20.0, 10.0)), mid.windFrom!!, 1.0)
    }
}

class WindChoiceTest {
    private val fc = WindChoice.forecastWind(20.0, 270.0, 1500.0)!!
    private val measured = Wind(-3.0, 0.0, 4, atMs = 1_000_000L, altitude = 1500.0) // 10.8 km/h from the east

    @org.junit.Test fun recentMeasuredWins() {
        val (w, isFc) = WindChoice.pick(measured, fc, 1_000_000L + 5 * 60_000, 1600.0)!!
        org.junit.Assert.assertFalse(isFc); org.junit.Assert.assertEquals(90.0, w.fromDeg, 0.5)
    }

    @org.junit.Test fun oldMeasuredFallsBackToForecast() {
        org.junit.Assert.assertTrue(WindChoice.pick(measured, fc, 1_000_000L + 25 * 60_000, 1500.0)!!.second)
    }

    @org.junit.Test fun measuredFarBelowFallsBackToForecast() {
        org.junit.Assert.assertTrue(WindChoice.pick(measured, fc, 1_000_000L + 60_000, 2200.0)!!.second)
    }

    @org.junit.Test fun noForecastKeepsOldMeasured() {
        org.junit.Assert.assertFalse(WindChoice.pick(measured, null, 1_000_000L + 60 * 60_000, 3000.0)!!.second)
        org.junit.Assert.assertNull(WindChoice.pick(null, null, 0, 0.0))
    }

    @org.junit.Test fun forecastWindDirection() {
        org.junit.Assert.assertEquals(270.0, fc.fromDeg, 0.5)
        org.junit.Assert.assertEquals(20.0, fc.speed * 3.6, 0.01)
    }
}

/** The phone clock and GPS time disagree (tablet clock not set): the flight must keep running normally. */
class ClockOffsetTest {
    private fun fix(t: Long, i: Int, speed: Double) =
        Fix(t, 18.5 + i * speed / 111_000.0, 73.8, 900.0, 900.0, null, speed, 0.0, 5f)

    private fun fly(offsetMs: Long): Pair<FlightComputer, Long> {
        val fc = FlightComputer()
        var wall = 1_800_000_000_000L
        fc.wallClock = { wall }
        val gps0 = wall - offsetMs
        var lat = 0
        // launch at 9 m/s, then slow soaring into wind at 2 m/s ground speed (not a landing: keeps moving)
        for (s in 0 until 300) {
            val speed = if (s < 30) 9.0 else 2.0
            lat += speed.toInt()
            fc.onFix(Fix(gps0 + s * 1000L, 18.5 + lat / 111_000.0, 73.8, 900.0, 900.0, null, speed, 0.0, 5f))
            fc.tick(wall)
            wall += 1000
        }
        return fc to wall
    }

    @org.junit.Test fun phoneClockAheadDoesNotLandTheFlight() {
        val (fc, _) = fly(offsetMs = -10 * 60_000L) // phone 10 min ahead of GPS
        org.junit.Assert.assertEquals(FlightPhase.FLYING, fc.data.phase)
        org.junit.Assert.assertTrue(fc.data.flightSeconds in 260..300)
    }

    @org.junit.Test fun timerRunsOnWithoutFixesWhateverTheOffset() {
        for (off in listOf(-600_000L, 0L, 45_000L, 600_000L)) {
            val (fc, endWall) = fly(off)
            val before = fc.data.flightSeconds
            var last = before
            for (k in 1..20) {
                fc.tick(endWall + k * 1000L)
                org.junit.Assert.assertTrue("offset $off: never backwards", fc.data.flightSeconds >= last)
                last = fc.data.flightSeconds
            }
            org.junit.Assert.assertTrue("offset $off: +20 s", fc.data.flightSeconds - before in 19..21)
        }
    }
}
