package com.skynav.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BleAndLiveTest {
    // ---------------- Bluetooth varios ----------------

    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
    private fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())

    @Test fun choosesTheSameChannelsAsAndroid() {
        val v = BleVario()
        // XCTracer / HM-10: text channel only, CoreBluetooth's short UUID spelling
        val hm10 = v.plan(listOf("FFE0"), listOf(BleVario.Characteristic("FFE1", true, false, true)))
        assertEquals(listOf("FFE1"), hm10.subscribe); assertEquals("Vario data", hm10.sends); assertNull(hm10.error)
        // Vector Vario: air values, its serial channel ignored; a read-only value polled
        val vvChars = listOf(
            BleVario.Characteristic("6E400003-B5A3-F393-E0A9-E50E24DCCA9E", true, false, false),
            BleVario.Characteristic("2A6D", true, false, true),
            BleVario.Characteristic("2FCE4891-0197-47E0-A825-D4777B9A5D67", true, false, true),
            BleVario.Characteristic("2A19", false, false, true))
        val vv = v.plan(listOf("2FCE4890-0197-47E0-A825-D4777B9A5D67", "180F"), vvChars)
        assertEquals(listOf("2A6D", "2FCE4891-0197-47E0-A825-D4777B9A5D67"), vv.subscribe)
        assertEquals(listOf("2A19"), vv.poll)
        assertEquals("Pressure · Vario · Battery", vv.sends)
        // a headset: nothing to read
        assertNotNull(v.plan(listOf("180A"), listOf(BleVario.Characteristic("2A29", false, false, true))).error)
    }

    @Test fun decodesValuesAndText() {
        val v = BleVario()
        val got = ArrayList<ExternalReading>()
        v.onReading = { r, _ -> got += r }
        v.onValue("2A6D", le32(1_013_250))                                     // 101325.0 Pa in 0.1 Pa → hPa
        assertEquals(1013.25, got.last().pressureHpa!!, 1e-9)
        v.onValue("2fce4891-0197-47e0-a825-d4777b9a5d67", le32(-23))            // −2.3 m/s
        assertEquals(-2.3, got.last().vario!!, 1e-9)
        val n = got.size
        v.onValue("2A70", le16(520))                                            // wind speed alone: nothing yet
        assertEquals(n, got.size)
        v.onValue("2A71", le16(27_000))                                         // + direction 270°
        assertEquals(5.2, got.last().windMs!!, 1e-9); assertEquals(270.0, got.last().windFromDeg!!, 1e-9)
        v.onValue("2A19", byteArrayOf(87))
        assertEquals(87, got.last().batteryPercent)
        // merged reading keeps the pressure while later values arrive
        assertEquals(1013.25, v.lastReading!!.pressureHpa!!, 1e-9)
        // NMEA over the text channel, split across packets as BLE does
        val line = "\$LK8EX1,95000,99999,150,25,999,*"
        val withSum = line.substring(0, line.length - 1) + "*" + fmt("%02X", line.substring(1, line.length - 1).fold(0) { a, c -> a xor c.code }) + "\r\n"
        val bytes = withSum.encodeToByteArray()
        v.onValue("FFE1", bytes.copyOfRange(0, 9)); v.onValue("FFE1", bytes.copyOfRange(9, bytes.size))
        assertEquals(950.0, got.last().pressureHpa!!, 1e-9)
    }

    // ---------------- live tracking ----------------

    private class FakeNet(var reply: String? = """{"pilots":[]}""") : LiveTransport {
        val requests = ArrayList<Pair<String, String?>>()
        val udp = ArrayList<Triple<String, Int, ByteArray>>()
        val replies = ArrayDeque<String?>()
        override fun request(url: String, jsonBody: String?): String? { requests += url to jsonBody; return if (replies.isNotEmpty()) replies.removeFirst() else reply }
        override fun sendUdp(host: String, port: Int, data: ByteArray) { udp += Triple(host, port, data) }
    }

    private val t0 = 1_764_724_530_000L
    private fun data(i: Int, phase: FlightPhase) = FlightData(timeMs = t0 + i * 1000L, hasFix = true, lat = 18.9 + i * 1e-4, lon = 73.8,
        altitude = 1200.0 + i, vario = 1.5, groundSpeed = 10.0, track = 90.0, phase = phase)

    private fun run(s: LiveSession, d: FlightData, now: Long) { s.onFix(d, now)?.let { s.perform(it) } }

    @Test fun groundUpdatesEveryTenSecondsAndReadsPilots() {
        val net = FakeNet("""{"pilots":[{"id":"p1","name":"Rohit Kawalay","glider":"Ozone","lat":18.95,"lon":73.85,"alt":1500,"vario":2.1,"trk":45,"t":${t0 / 1000 - 5}}]}""")
        val s = LiveSession(net)
        s.config = LiveConfig(server = "https://live.example/", deviceId = "dev1", pilotName = "Me", showNearby = true)
        for (i in 0 until 25) run(s, data(i, FlightPhase.ON_GROUND), t0 + i * 1000L)
        assertEquals(3, net.requests.size)                                       // t = 0, 10, 20 s
        assertTrue(net.requests.all { it.first == "https://live.example/api/pos" })
        val body = Json.parse(net.requests[0].second!!).obj()
        assertEquals(false, body["share"]); assertEquals("Me", body["name"]); assertEquals(0, body["pts"].arr().size)
        // every field the Android app sends is there
        val androidKeys = listOf("pts", "id", "name", "sn", "glider", "lat", "lon", "alt", "vario", "spd", "trk", "t", "share", "more",
            "xc", "tri", "xp", "ft", "w", "st", "tz", "pub", "arc", "ak", "cls", "op", "at", "th")
        assertTrue(body.keys.containsAll(androidKeys))
        assertEquals(1, s.pilots.size); assertEquals("ROH", s.pilots[0].mapName); assertEquals(1500, s.pilots[0].alt)
    }

    @Test fun sharedTrackSurvivesNoSignalAndLandingIsSent() {
        val net = FakeNet()
        val s = LiveSession(net)
        s.config = LiveConfig(server = "https://live.example", shareLive = true, skylinesEnabled = true, skylinesKey = "abcdef12")
        net.reply = null                                                         // no signal for the first 30 s
        for (i in 0 until 31) run(s, data(i, FlightPhase.FLYING), t0 + i * 1000L)
        net.reply = """{"pilots":[],"fast":false}"""
        for (i in 31 until 41) run(s, data(i, FlightPhase.FLYING), t0 + i * 1000L)
        val sent = net.requests.last().second!!
        assertEquals(41, Json.parse(sent).obj()["pts"].arr().size)               // the whole backlog, one point a second
        assertEquals(true, Json.parse(sent).obj()["share"])
        run(s, data(42, FlightPhase.FLYING), t0 + 42_000)
        // landed: one last update marked "landed"
        run(s, data(43, FlightPhase.LANDED), t0 + 43_000)
        assertEquals("landed", Json.parse(net.requests.last().second!!).obj()["st"])
        // SkyLines: a 48-byte packet every 5 s while flying, to SkyLines' server
        assertTrue(net.udp.size in 8..10)
        assertTrue(net.udp.all { it.first == SkyLines.HOST && it.second == SkyLines.PORT && it.third.size == 48 })
    }

    @Test fun liveTrack24SessionPerFlight() {
        val net = FakeNet()
        net.replies.addAll(listOf(null, "0;OK\n12345", "0;OK"))                  // pos, login (code, then the user id), point
        val s = LiveSession(net)
        s.config = LiveConfig(server = "https://live.example", lt24Enabled = true, lt24AppKey = "K", lt24AppSecret = "S",
            lt24User = "pilot", lt24Pass = "pw", appVersion = "0.9.58", deviceId = "dev1")
        for (i in 0 until 21) run(s, data(i, FlightPhase.FLYING), t0 + i * 1000L)
        val lt = net.requests.map { it.first }.filter { "livetrack24" in it }
        assertTrue(lt.size >= 3)
        assertTrue(lt[0].contains("getUserID") || lt[0].contains("login") || lt[0].contains("user"))
        assertTrue(lt.drop(1).all { "12345" in it })                              // the user id from the login
        run(s, data(22, FlightPhase.LANDED), t0 + 22_000)
        val end = net.requests.map { it.first }.last { "livetrack24" in it }
        assertTrue(end != lt.last())                                              // the session was closed
    }
}
