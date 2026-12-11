package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandTest {
    private fun p(s: String) = VoiceParser.parse(s)

    @Test fun parsesCommands() {
        assertEquals(VoiceCommand.Find("mangesh"), p("Find Mangesh"))
        assertEquals(VoiceCommand.Find("mangesh"), p("Where is Mangesh?"))
        assertEquals(VoiceCommand.GoTo("mangesh"), p("Go to Mangesh"))
        assertEquals(VoiceCommand.GoTo("kamshet"), p("goto Kamshet"))
        assertEquals(VoiceCommand.GoToTurnpoint(1), p("Go to TP1"))
        assertEquals(VoiceCommand.GoToTurnpoint(1), p("go to TP 1"))
        assertEquals(VoiceCommand.GoToTurnpoint(3), p("go to turn point three"))
        assertEquals(VoiceCommand.GoToTurnpoint(2), p("go to teepee two"))
        assertEquals(VoiceCommand.GoToTakeoff, p("go to takeoff"))
        assertEquals(VoiceCommand.GoToGoal, p("go to goal"))
        assertEquals(VoiceCommand.Page(2), p("show page 2"))
        assertEquals(VoiceCommand.Page(2), p("Page two"))
        assertEquals(VoiceCommand.Page(2), p("show page to"))
        assertEquals(VoiceCommand.NextPage, p("next page"))
        assertEquals(VoiceCommand.Pick(1), p("1"))
        assertEquals(VoiceCommand.Pick(1), p("one"))
        assertEquals(VoiceCommand.Pick(2), p("number two"))
        assertEquals(VoiceCommand.Pick(2), p("the second one"))
        assertEquals(VoiceCommand.Cancel, p("Stop go to"))
        assertEquals(VoiceCommand.NorthUp, p("north up"))
        assertEquals(VoiceCommand.Unknown("hello there"), p("hello there"))
    }

    @Test fun matchesNames() {
        val names = listOf("Mangesh D", "Mangesh C", "Rohit K", "Altaf Shaikh")
        val codes = listOf("MD", "MC", "RK", "AS")
        assertEquals(listOf(0, 1), NameMatch.rank("mangesh", names, codes).sorted())
        assertEquals(listOf(0), NameMatch.rank("mangesh d", names, codes))
        assertEquals(listOf(1), NameMatch.rank("mangesh see", names, codes).take(1))
        assertEquals(listOf(2), NameMatch.rank("rohit", names, codes))
        assertEquals(listOf(2), NameMatch.rank("rohith", names, codes))     // recogniser spelling
        assertEquals(listOf(2), NameMatch.rank("RK", names, codes))
        assertEquals(listOf(3), NameMatch.rank("altaf", names, codes))
        assertEquals(emptyList<Int>(), NameMatch.rank("suresh", names, codes))
    }
}

class HillAheadTest {
    private fun result(ground: List<Double>, startAlt: Double, glide: Double = 8.0): SideProfile.Result {
        val n = ground.size
        val dist = DoubleArray(n) { it * 200.0 }
        return SideProfile.Result(dist.last(), dist, ground.map { it as Double? }.toTypedArray(), startAlt, glide,
            null, null, null, emptyList(), null, null)
    }
    @Test fun flatValleyIsNotAHill() {
        // 1000 m above a flat valley: the glide meets the ground far away, but nothing rises
        val r = result(List(60) { 600.0 }, 1600.0)
        assertEquals(null, SideProfile.hillAhead(r))
    }
    @Test fun ridgeWithin50mIsAHill() {
        // ridge 3 km ahead; glide line there = 1600 - 2800/8 = 1250; ridge 1210 → 40 m below the line
        val g = List(40) { i -> if (i in 14..17) 1210.0 else 650.0 }
        val r = result(g, 1600.0)
        assertEquals(2800.0, SideProfile.hillAhead(r)!!, 1.0)
    }
    @Test fun ridge175mBelowIsFine() {
        // 175 m below the line: was a hill with the old 200 m margin, not with 50 m
        val g = List(40) { i -> if (i in 14..17) 1050.0 else 650.0 }
        assertEquals(null, SideProfile.hillAhead(result(g, 1600.0)))
    }
    @Test fun ridgeBeyond5kmIsIgnored() {
        // a ridge right on the glide line, but 7 km away
        val g = List(60) { i -> if (i in 35..38) 1600.0 - 7000.0 / 8 else 650.0 }
        assertEquals(null, SideProfile.hillAhead(result(g, 1600.0)))
    }
    @Test fun onHillsFromTheTerrainAround() {
        val flat = GroundElevation { _, _ -> 600.0 }
        assertEquals(false, SideProfile.onHills(flat, 18.76, 73.55))
        // a slope rising 75 m in 300 m to the east (and falling 75 m to the west)
        val slope = GroundElevation { _, lon -> 600.0 + (lon - 73.55) * 111_195.0 * 0.25 }
        assertEquals(true, SideProfile.onHills(slope, 18.76, 73.55))
        // 51 m above the lowest ground within 300 m: off when coming from flat, still on when already on hills (margin)
        val gentle = GroundElevation { _, lon -> 600.0 + (lon - 73.55) * 111_195.0 * 0.17 }
        assertEquals(false, SideProfile.onHills(gentle, 18.76, 73.55))
        assertEquals(true, SideProfile.onHills(gentle, 18.76, 73.55, wasHills = true))
        assertEquals(null, SideProfile.onHills(GroundElevation { _, _ -> null }, 18.76, 73.55))
        // at the foot of a hill: flat to the west, rising steeply east of here: not on the hill (fields are here)
        val foot = GroundElevation { _, lon -> 600.0 + maxOf(0.0, (lon - 73.55) * 111_195.0 * 0.4) }
        assertEquals(false, SideProfile.onHills(foot, 18.76, 73.55))
        // a ridge top: falling away on both sides
        val top = GroundElevation { _, lon -> 900.0 - kotlin.math.abs(lon - 73.55) * 111_195.0 * 0.3 }
        assertEquals(true, SideProfile.onHills(top, 18.76, 73.55))
    }
}

class NmeaGpsTest {
    @Test fun rmcWithGgaGivesAFix() {
        val got = ArrayList<Fix>()
        val g = NmeaGps { got += it }
        g.feed("\$GPGGA,123519,4807.038,N,01131.000,E,1,08,0.9,545.4,M,46.9,M,,*47")
        g.feed("\$GPRMC,123519,A,4807.038,N,01131.000,E,022.4,084.4,230394,003.1,W*6A")
        assertEquals(1, got.size)
        val f = got[0]
        assertEquals(48.1173, f.lat, 1e-4); assertEquals(11.5167, f.lon, 1e-4)
        assertEquals(545.4, f.mslAltitude!!, 0.01); assertEquals(592.3, f.gpsAltitude, 0.01)
        assertEquals(22.4 * 0.514444, f.groundSpeed, 0.01); assertEquals(84.4, f.track, 0.01)
        assertEquals(java.time.Instant.parse("1994-03-23T12:35:19Z").toEpochMilli(), f.timeMs)
    }
    @Test fun noFixGivesNothing() {
        val got = ArrayList<Fix>()
        val g = NmeaGps { got += it }
        g.feed("\$GPGGA,123519,,,,,0,00,,,M,,M,,")
        g.feed("\$GPRMC,123519,V,,,,,,,230394,,")
        assertEquals(0, got.size)
    }
    @Test fun southWestAndGnss() {
        val got = ArrayList<Fix>()
        val g = NmeaGps { got += it }
        g.feed("\$GNGGA,101010.00,3351.200,S,07024.300,W,1,10,1.0,1200.0,M,30.0,M,,")
        g.feed("\$GNRMC,101010.00,A,3351.200,S,07024.300,W,10.0,180.0,221126,,,A")
        assertEquals(1, got.size); assertEquals(-33.8533, got[0].lat, 1e-4); assertEquals(-70.405, got[0].lon, 1e-4)
    }
    /** A vario that leaves course and speed empty: both from the positions (it was 0° and 0 m/s every second). */
    @Test fun emptyCourseFromPositions() {
        val got = ArrayList<Fix>()
        val g = NmeaGps { got += it }
        // heading east: 0.010' of longitude in one second at 48° N ≈ 12.4 m/s
        g.feed("\$GPGGA,120000,4800.000,N,01100.000,E,1,08,0.9,1000.0,M,47.0,M,,")
        g.feed("\$GPRMC,120000,A,4800.000,N,01100.000,E,,,231126,,")
        g.feed("\$GPGGA,120001,4800.000,N,01100.010,E,1,08,0.9,1000.0,M,47.0,M,,")
        g.feed("\$GPRMC,120001,A,4800.000,N,01100.010,E,,,231126,,")
        assertEquals(2, got.size)
        assertEquals(90.0, got[1].track, 1.0)
        assertEquals(0.010 / 60 * 111_195.0 * kotlin.math.cos(Math.toRadians(48.0)), got[1].groundSpeed, 0.3)
    }
    @Test fun xctracerOwnSentence() {
        val got = ArrayList<Fix>()
        val g = NmeaGps { got += it }
        g.feed("\$XCTRC,2026,11,22,7,15,30,50,18.75000,73.42000,1450.5,36.0,90.0,1.2,,,,950.12,88")
        assertEquals(1, got.size); assertEquals(10.0, got[0].groundSpeed, 0.01); assertEquals(1450.5, got[0].mslAltitude!!, 0.01)
    }
}
